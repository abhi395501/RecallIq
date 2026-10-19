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

## Configuration

Key settings in `src/main/resources/application.yml`:

- `server.port: 8086`
- `spring.datasource.url: jdbc:postgresql://localhost:5433/recalliq`
- `spring.ai.openai.api-key: ${OPENAI_API_KEY}`
- Embedding model: `text-embedding-3-small` (1536 dimensions)
- Chat model: `gpt-4o-mini`
- Max upload size: 10 MB per file

Database schema is initialized from `src/main/resources/schema.sql` (`sql.init.mode: always`).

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