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
│   └── RagController.java        # POST /api/rag/ask
└── service/
    ├── AnswerGenerator.java
    ├── ContextAssembler.java
    ├── DocumentIngestionService.java
    ├── DocumentTextExtractor.java
    ├── GroundedAnswerGenerator.java
    ├── PassageRetriever.java
    ├── RagService.java
    ├── RetrievedContextAssembler.java
    ├── SemanticPassageRetriever.java
    └── TextChunker.java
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

3. Run the application:

   ```sh
   ./mvnw spring-boot:run
   ```

   The app runs on `http://localhost:8086`.

4. Open the UI at `http://localhost:8086`, upload documents, and ask questions.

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

Use Railway's variable-reference picker to populate the database values from
the PostgreSQL service. The app also accepts the standard
`SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, and
`SPRING_DATASOURCE_PASSWORD` variables if you prefer to provide a JDBC URL
directly. Railway sets `PORT`; the app uses it automatically.

Ensure pgvector is available and enabled for the database before deploying.
The app initializes its vector-store schema and runs the idempotent
`src/main/resources/schema.sql` on startup. The database must be persistent;
do not use container-local storage for uploaded-document metadata or vectors.

After deployment, generate a Railway public domain and test the UI, document
upload, document listing, and question-answer flow. The current security
configuration allows unauthenticated access to these features, so add access
protection before sharing the URL publicly.

## Configuration

Key settings in `src/main/resources/application.yml`:

- `server.port: ${PORT:8086}`
- Database connection: Railway `PGHOST`, `PGPORT`, `PGDATABASE`, `PGUSER`,
  and `PGPASSWORD`; local development defaults to Docker Compose
- `spring.ai.openai.api-key: ${OPENAI_API_KEY}`
- Embedding model: `text-embedding-3-small` (1536 dimensions)
- Chat model: `gpt-4o-mini`
- Max upload size: 10 MB per file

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

## Tests

```sh
./mvnw test
```

## License

MIT