import { useState, useEffect, type FormEvent } from 'react'

interface PdfDocumentResponse {
    id: number;
    fileName: string;
    fileSize: number;
    uploadTimestamp: string;
    chunkCount: number;
}

interface SourceChunk {
    id: string;
    text: string;
    score?: number | null;
    metadata: {
        pdfDocumentName?: string;
        page_number?: number;
    };
}

interface ChatResponse {
    message: string;
    sources: SourceChunk[];
}

interface ChatEntry {
    userQuestion: string;
    llmAnswer: string;
}

function ChatBox() {
    const [question, setQuestion] = useState("")
    const [history, setHistory] = useState<ChatEntry[]>([])
    const [errorMessage, setErrorMessage] = useState("")
    const [isLoading, setIsLoading] = useState(false)
    const [sources, setSources] = useState<SourceChunk[]>([])
    const [documents, setDocuments] = useState<PdfDocumentResponse[]>([])
    const [selectedDocIds, setSelectedDocIds] = useState<number[]>([])
    const [conversationId, setConversationId] = useState(() => crypto.randomUUID())

    useEffect(() => {
        async function loadDocuments() {
            try {
                const response = await fetch("http://localhost:8080/api/documents")
                if (!response.ok) return
                const data: PdfDocumentResponse[] = await response.json()
                setDocuments(data)
            } catch (error) {
                console.error("[Chat] Failed to load documents:", error)
            }
        }
        loadDocuments()
    }, [])

    function toggleDocument(id: number) {
        if (selectedDocIds.includes(id)) {
            const updated = selectedDocIds.filter((docId) => docId !== id)
            setSelectedDocIds(updated)
        } else {
            setSelectedDocIds([...selectedDocIds, id])
        }
    }

    function startNewChat() {
        setHistory([])
        setSources([])
        setErrorMessage("")
        setConversationId(crypto.randomUUID())
    }

    async function askQuestion(e: FormEvent) {
        e.preventDefault()
        setErrorMessage("")
        if (!question.trim()) return
        setIsLoading(true)
        try {
            const response = await fetch("http://localhost:8080/api/chat", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({
                    userQuery: question,
                    documentIds: selectedDocIds,
                    conversationId: conversationId
                })
            })
            const data: ChatResponse = await response.json()
            if (!response.ok) {
                setErrorMessage("Error: " + data.message)
                return
            }

            setHistory((prev) => [...prev, { userQuestion: question, llmAnswer: data.message }])
            setSources(data.sources)
            setQuestion("")
        } catch (error) {
            console.error("[Chat] Network failure:", error)
            setErrorMessage("Could not reach the backend")
        } finally {
            setIsLoading(false)
        }
    }

    return (
        <section>
            <h2>2. Ask a Question</h2>

            <div>
                <h3>PDF Vault</h3>
                <p>
                    {selectedDocIds.length === 0
                        ? "Searching: All PDFs"
                        : `Searching: ${selectedDocIds.length} selected PDF(s)`}
                </p>
                {documents.map((doc) => (
                    <div key={doc.id}>
                        <label>
                            <input
                                type="checkbox"
                                checked={selectedDocIds.includes(doc.id)}
                                onChange={() => toggleDocument(doc.id)}
                            />
                            {" "}{doc.fileName} ({doc.chunkCount} chunks)
                        </label>
                    </div>
                ))}
                {selectedDocIds.length > 0 && (
                    <button type="button" onClick={() => setSelectedDocIds([])}>
                        Clear Selection
                    </button>
                )}
            </div>

            <hr />

            <form onSubmit={(e) => askQuestion(e)}>
                <input
                type={"text"}
                placeholder={"Ask a question"}
                value={question}
                onChange={(e)=> setQuestion(e.target.value)}
                />
                <button type={"submit"} disabled={isLoading}>{isLoading ? "Thinking..." : "Ask"}</button>
                <button type={"button"} onClick={startNewChat} disabled={isLoading}>New Chat</button>
            </form>

            <p>{errorMessage}</p>

            {
                history.map((entry, index) => (
                <div key={index}>
                    <p>Q: {entry.userQuestion}</p>
                    <p>A: {entry.llmAnswer}</p>
                    <hr />
                </div>
            ))}

            {sources.length > 0 && (
                <div>
                    <h3>Raw Source Chunks ({sources.length})</h3>
                    {sources.map((chunk) => (
                        <div key={chunk.id}>
                            <p>Pdf name: {chunk.metadata.pdfDocumentName}</p>
                            <p>Page {chunk.metadata.page_number}</p>
                            <p>
                                Match: {chunk.score != null ? `${Math.round(chunk.score * 100)}%` : "N/A"}
                            </p>
                            <p>{chunk.text}</p>
                        </div>
                    ))}
                </div>
            )}
        </section>
    )
}

export default ChatBox
