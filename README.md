# pdf-rag

A full-stack RAG (Retrieval-Augmented Generation) app for uploading PDFs and asking questions against their contents.

## What it does

- **PDF upload & indexing:** Extracts text from uploaded PDFs, splits it into chunks, generates embeddings and stores them in PostgreSQL (`pgvector`).
- **Inline PDF viewer:** Stores the original PDF bytes in PostgreSQL and serves them inline so uploaded files can be previewed in a modal from the Documents page.
- **Scoped RAG chat:** Filter search to specific PDFs or query across all uploaded documents, with similarity-threshold filtering and source citations (file name, page number, match score).
- **Streaming responses & query rewriting:** Streams tokens over Server-Sent Events (SSE) and rewrites follow-up questions using recent conversation context before vector search.
- **Persistent chat history:** Stores conversations and messages in PostgreSQL so you can switch back to previous chats, continue them, or delete them.

## Tech stack

- **Backend:** Java 21, Spring Boot, Spring AI, Spring Data JPA, PostgreSQL + pgvector
- **Frontend:** React, TypeScript, Vite
- **Testing & tooling:** JUnit 5, Mockito, Testcontainers, Docker Compose

## API overview

| Method | Path | Description |
| :--- | :--- | :--- |
| `GET` | `/api/documents` | List uploaded PDFs |
| `POST` | `/api/documents/upload` | Upload, chunk, embed, and store a PDF |
| `GET` | `/api/documents/{id}/content` | Stream the stored PDF inline (`application/pdf`) |
| `DELETE` | `/api/documents/{id}` | Delete a PDF, its stored file, and its vector chunks |
| `POST` | `/api/chat` | Ask a question (standard JSON response) |
| `POST` | `/api/chat/stream` | Ask a question with SSE token streaming |
| `GET` | `/api/chats` | List saved conversations (newest first) |
| `GET` | `/api/chats/{id}/messages` | Get all messages for a conversation |
| `DELETE` | `/api/chats/{id}` | Delete a conversation and its messages |

## Running locally

### Prerequisites

- Java 21
- Node.js 20+
- Docker (for PostgreSQL + pgvector)
- A Google GenAI API key

### Setup

1. Create a `.env` file from `.env.example` and add your API key and database credentials:
   ```bash
   cp .env.example .env
   ```

2. Start PostgreSQL (`pgvector` on port `5433`):
   ```bash
   docker compose up -d
   ```

3. Start the Spring Boot backend (`http://localhost:8080`):
   ```bash
   ./mvnw spring-boot:run
   ```

4. Start the React frontend (`http://localhost:5173`):
   ```bash
   cd frontend
   npm install
   npm run dev
   ```

## Running tests

```bash
./mvnw test
```
