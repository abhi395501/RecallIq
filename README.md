# RecallIQ

AI-powered personal knowledge assistant using Retrieval-Augmented Generation (RAG). Upload documents (PDF, DOCX, ODT, TXT, Markdown) and ask grounded questions that cite the passages they come from.

## Tech stack

- Spring Boot 4.1.1, Java 21
- Spring AI 2.0.1 (OpenAI chat + embeddings, pgvector vector store)
- PostgreSQL with pgvector
- Spring Batch, Spring JDBC, Spring Security
- Apache PDFBox / Apache POI for document text extraction

## Project structure

```
src/main/java/com/example/recallIQ/
├── RecallIqApplication.java
├── SecurityConfig.java
├── controller/
│   ├── ApiExceptionHandler.java
│   ├── DocumentController.java   # POST /api/documents (upload), GET /api/documents (list)
│   ├── RagController.java        # POST /api/rag/ask
│   └── WorkspaceController.java  # Session and Admin login/logout
└── service/
    ├── AnswerGenerator.java
    ├── ContextAssembler.java
    ├── DocumentIngestionService.java
    ├── DocumentTextExtractor.java
    ├── GroundedAnswerGenerator.java
    ├── PublicWorkspaceCleanup.java
    ├── PassageRetriever.java
    ├── RateLimitBucketStore.java
    ├── RateLimitService.java
    ├── RagService.java
    ├── RetrievedContextAssembler.java
    ├── SemanticPassageRetriever.java
    ├── TextChunker.java
    ├── Workspace.java
    └── WorkspaceService.java
src/main/resources/
├── application.yml
├── schema.sql
├── static/index.html             # SPA frontend
└── templates/
```

## Prerequisites

- Java 21
- Docker and Docker Compose (for PostgreSQL/pgvector)
- OpenAI API key

## Run

1. Start the database:

   ```sh
   docker compose up -d
   ```

2. Set your OpenAI API key:

   ```sh
   $env:OPENAI_API_KEY="sk-..."   # PowerShell
   export OPENAI_API_KEY="sk-..."  # bash
   ```

3. Configure Admin access (use strong values and do not commit them):

   ```powershell
   $env:RECALLIQ_ADMIN_USERNAME="your-admin-name"
   $env:RECALLIQ_ADMIN_PASSWORD="a-long-unique-password"
   ```

   On bash, use `export RECALLIQ_ADMIN_USERNAME=...` and
   `export RECALLIQ_ADMIN_PASSWORD=...`.

4. Run the application:

   ```sh
   ./mvnw spring-boot:run
   ```

   The app runs on `http://localhost:8086`.

5. Open the UI at `http://localhost:8086`, sign in as Admin to use your private
   library, or stay in the anonymous public demo workspace.

## Deploy on Railway

The app can be deployed as a Docker service. Push this repository to GitHub,
create a Railway project from the repository, and let Railway build the
included `Dockerfile`. Add a PostgreSQL service that supports pgvector, then
configure the app service with these variables:

| Variable | Value |
| --- | --- |
| `OPENAI_API_KEY` | Your OpenAI API key |
| `PGHOST` | PostgreSQL host from the database service |
| `PGPORT` | PostgreSQL port from the database service |
| `PGDATABASE` | Database name |
| `PGUSER` | Database username |
| `PGPASSWORD` | Database password |
| `RECALLIQ_ADMIN_USERNAME` | Admin login name |
| `RECALLIQ_ADMIN_PASSWORD` | Strong Admin password |

Use Railway's variable-reference picker to populate the database values from
the PostgreSQL service. The app also accepts the standard
`SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, and
`SPRING_DATASOURCE_PASSWORD` variables if you prefer to provide a JDBC URL
directly. Railway sets `PORT`; the app uses it automatically.

Ensure pgvector is available and enabled for the database before deploying.
The app initializes its vector-store schema and runs the idempotent
`src/main/resources/schema.sql` on startup. The database must be persistent;
do not use container-local storage for uploaded-document metadata or vectors.

After deployment, generate a Railway public domain and test the public upload
and question-answer flow, then sign in as Admin and verify that the two
libraries are separate before sharing the URL.

### Public demo and Admin workspaces

- Visitors do not need an account or password. Their browser receives a random,
  HttpOnly session cookie, and each public workspace sees only its own files
  and search results.
- Each public workspace can index at most 3 files, each no larger than 10 MB.
  The server enforces both limits; uploads over the role limit receive an
  explicit error.
- To limit automated abuse and AI spend, Admin sign-in allows 5 attempts per
  client IP per 15 minutes; each client IP can create at most 20 public
  workspaces and upload 10 files per hour. Public workspaces allow 20 questions
  per hour, with an additional 30-question-per-hour client-IP limit. Admin
  workspaces allow 120 questions per hour. Throttled API responses return
  HTTP 429 and a `Retry-After` header. The counters are stored in PostgreSQL so
  they are shared across app instances, and only SHA-256 hashes of client
  identities are stored.
- Public workspaces, their documents, and vector chunks are deleted after 24
  hours without activity. Cleanup runs every 15 minutes, so deletion may occur
  shortly after the 24-hour mark.
- Admin sign-in uses `RECALLIQ_ADMIN_USERNAME` and
  `RECALLIQ_ADMIN_PASSWORD`. Admin documents are private from public sessions
  and are not subject to the public file-count limit or automatic deletion.
  Admin sessions expire after 12 hours. If either secret is unset, Admin
  sign-in is disabled.
- Documents already in the database are assigned to the Admin workspace on
  startup. Keep a persistent PostgreSQL database so these documents remain
  available.
- The session token is stored in PostgreSQL only as a SHA-256 hash. Use HTTPS
  for a public deployment; the app marks cookies Secure when served over HTTPS.

## Configuration

Key settings in `src/main/resources/application.yml`:

- `server.port: ${PORT:8086}`
- Database connection: Railway `PGHOST`, `PGPORT`, `PGDATABASE`, `PGUSER`,
  and `PGPASSWORD`; local development defaults to Docker Compose
- `spring.ai.openai.api-key: ${OPENAI_API_KEY}`
- Embedding model: `text-embedding-3-small` (1536 dimensions)
- Chat model: `gpt-4o-mini`
- Max upload size: 10 MB per file
- Public demo: 3 files per workspace and 24 hours of inactivity retention
- Admin credentials: `RECALLIQ_ADMIN_USERNAME` and `RECALLIQ_ADMIN_PASSWORD`
- Request throttles: 5 Admin login attempts / 15 minutes per client IP;
  20 public workspaces and 10 uploads / hour per client IP;
  20 public questions / hour per workspace plus 30 / hour per client IP;
  120 Admin questions / hour

Database schema is initialized from `src/main/resources/schema.sql`
(`sql.init.mode: always`).

## API

### Upload a document

```
POST /api/documents
Content-Type: multipart/form-data

file: <PDF | DOCX | ODT | TXT | MD>
```

### List documents

```
GET /api/documents
```

### Ask a question

```
POST /api/rag/ask
Content-Type: application/json

{ "question": "What does the document say about ...?" }
```

Response includes an answer grounded in the indexed files with source citations.

### Workspace and Admin endpoints

- `GET /api/session` creates or refreshes the browser's anonymous workspace and
  returns its role and current file count.
- `POST /api/admin/login` accepts `{"username":"...","password":"..."}` and
  switches the browser to the Admin workspace.
- `POST /api/admin/logout` signs out and starts a fresh public workspace.

## Tests

```sh
./mvnw test
```

## License

MIT