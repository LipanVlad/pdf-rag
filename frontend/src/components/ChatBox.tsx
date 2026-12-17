import { useState, useEffect, useRef, type FormEvent } from 'react'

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

interface ErrorResponse {
    message: string;
}

interface ChatEntry {
    userQuestion: string;
    llmAnswer: string;
}

interface ChatConversationResponse {
    id: string;
    title: string;
    updatedAt: string;
}

interface ChatMessageResponse {
    id: number;
    role: string;
    content: string;
    createdAt: string;
}

function toChatEntries(messages: ChatMessageResponse[]): ChatEntry[] {
    const entries: ChatEntry[] = []
    for (const msg of messages) {
        if (msg.role === "USER") {
            entries.push({ userQuestion: msg.content, llmAnswer: "" })
        } else if (msg.role === "ASSISTANT") {
            if (entries.length === 0) {
                entries.push({ userQuestion: "", llmAnswer: msg.content })
            } else {
                entries[entries.length - 1] = {
                    ...entries[entries.length - 1],
                    llmAnswer: msg.content
                }
            }
        }
    }
    return entries
}

function ChatBox() {
    const [question, setQuestion] = useState("")
    const [history, setHistory] = useState<ChatEntry[]>([])
    const [conversations, setConversations] = useState<ChatConversationResponse[]>([])
    const [errorMessage, setErrorMessage] = useState("")
    const [isLoading, setIsLoading] = useState(false)
    const [sources, setSources] = useState<SourceChunk[]>([])
    const [documents, setDocuments] = useState<PdfDocumentResponse[]>([])
    const [selectedDocIds, setSelectedDocIds] = useState<number[]>([])
    const [conversationId, setConversationId] = useState<string>(() => crypto.randomUUID())
    const abortControllerRef = useRef<AbortController | null>(null)

    async function loadConversations() {
        try {
            const response = await fetch("http://localhost:8080/api/chats")
            if (!response.ok) return
            const data: ChatConversationResponse[] = await response.json()
            setConversations(data)
        } catch (error) {
            console.error("[Chat] Failed to load conversations:", error)
        }
    }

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
        loadConversations()

        return () => {
            abortControllerRef.current?.abort()
        }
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
        abortControllerRef.current?.abort()
        setHistory([])
        setSources([])
        setErrorMessage("")
        setConversationId(crypto.randomUUID())
    }

    async function selectConversation(id: string) {
        abortControllerRef.current?.abort()
        setErrorMessage("")
        setSources([])
        try {
            const response = await fetch(`http://localhost:8080/api/chats/${id}/messages`)
            if (!response.ok) {
                setErrorMessage("Error: Could not load conversation")
                return
            }
            const messages: ChatMessageResponse[] = await response.json()
            setConversationId(id)
            setHistory(toChatEntries(messages))
        } catch (error) {
            console.error("[Chat] Failed to load messages:", error)
            setErrorMessage("Could not reach the backend")
        }
    }

    async function deleteConversation(id: string) {
        setErrorMessage("")
        try {
            const response = await fetch(`http://localhost:8080/api/chats/${id}`, {
                method: "DELETE"
            })
            if (!response.ok) {
                setErrorMessage("Error: Could not delete conversation")
                return
            }
            setConversations((prev) => prev.filter((c) => c.id !== id))
            if (id === conversationId) {
                startNewChat()
            }
        } catch (error) {
            console.error("[Chat] Failed to delete conversation:", error)
            setErrorMessage("Could not reach the backend")
        }
    }

    function handleSseEvent(rawEvent: string) {
        const lines = rawEvent.split("\n")
        let eventName = ""
        const dataLines: string[] = []

        for (const line of lines) {
            if (line.startsWith("event:")) {
                eventName = line.slice(6).trim()
            } else if (line.startsWith("data:")) {
                dataLines.push(line.slice(5).trim())
            }
        }

        const dataText = dataLines.join("\n")
        if (!dataText) return

        if (eventName === "sources") {
            setSources(JSON.parse(dataText) as SourceChunk[])
        } else if (eventName === "token") {
            const payload = JSON.parse(dataText) as { text: string }
            setHistory((prev) => {
                if (prev.length === 0) return prev
                const updated = [...prev]
                const lastIndex = updated.length - 1
                updated[lastIndex] = {
                    ...updated[lastIndex],
                    llmAnswer: updated[lastIndex].llmAnswer + payload.text
                }
                return updated
            })
        } else if (eventName === "error") {
            const payload = JSON.parse(dataText) as { message: string }
            setErrorMessage("Error: " + payload.message)
        }
    }

    async function askQuestion(e: FormEvent) {
        e.preventDefault()
        setErrorMessage("")
        const askedQuestion = question.trim()
        if (!askedQuestion) return

        abortControllerRef.current?.abort()
        const controller = new AbortController()
        abortControllerRef.current = controller
        setIsLoading(true)

        try {
            const response = await fetch("http://localhost:8080/api/chat/stream", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({
                    userQuery: askedQuestion,
                    documentIds: selectedDocIds,
                    conversationId: conversationId
                }),
                signal: controller.signal
            })

            if (!response.ok) {
                const err: ErrorResponse = await response.json()
                setErrorMessage("Error: " + err.message)
                return
            }

            if (!response.body) {
                setErrorMessage("Error: Streaming not supported by browser")
                return
            }

            setHistory((prev) => [...prev, { userQuestion: askedQuestion, llmAnswer: "" }])
            setQuestion("")

            const reader = response.body.getReader()
            const decoder = new TextDecoder()
            let buffer = ""

            while (true) {
                const { value, done } = await reader.read()
                if (done) break

                buffer += decoder.decode(value, { stream: true }).replace(/\r\n/g, "\n")
                const events = buffer.split("\n\n")
                buffer = events.pop() ?? ""

                for (const rawEvent of events) {
                    if (rawEvent.trim()) {
                        handleSseEvent(rawEvent)
                    }
                }
            }

            if (buffer.trim()) {
                handleSseEvent(buffer)
            }

            await loadConversations()
        } catch (error) {
            if (error instanceof DOMException && error.name === "AbortError") {
                return
            }
            console.error("[Chat] Network failure:", error)
            setErrorMessage("Could not reach the backend")
        } finally {
            setIsLoading(false)
        }
    }

    return (
        <div className="page-stack">
            <div className="scope-bar">
                <div className="scope-top">
                    <span className="muted">
                        {selectedDocIds.length === 0
                            ? "Searching all documents"
                            : `Searching ${selectedDocIds.length} selected`}
                    </span>
                    <div className="scope-actions">
                        {selectedDocIds.length > 0 && (
                            <button
                                type="button"
                                className="btn-link"
                                onClick={() => setSelectedDocIds([])}
                            >
                                Clear filter
                            </button>
                        )}
                        <button type="button" className="btn-link" onClick={startNewChat}>
                            New chat
                        </button>
                    </div>
                </div>

                {documents.length === 0 ? (
                    <p className="muted">No documents uploaded yet.</p>
                ) : (
                    <div className="scope-list">
                        {documents.map((doc) => {
                            const isSelected = selectedDocIds.includes(doc.id)
                            return (
                                <label
                                    key={doc.id}
                                    className={`scope-chip${isSelected ? " selected" : ""}`}
                                >
                                    <input
                                        type="checkbox"
                                        checked={isSelected}
                                        onChange={() => toggleDocument(doc.id)}
                                    />
                                    <span>{doc.fileName}</span>
                                </label>
                            )
                        })}
                    </div>
                )}
            </div>

            {conversations.length > 0 && (
                <div className="history-bar">
                    <div className="history-top">
                        <span className="muted">History ({conversations.length})</span>
                    </div>
                    <div className="history-list">
                        {conversations.map((conv) => {
                            const isActive = conv.id === conversationId
                            return (
                                <div
                                    key={conv.id}
                                    className={`history-item${isActive ? " active" : ""}`}
                                >
                                    <button
                                        type="button"
                                        className="history-title-btn"
                                        onClick={() => selectConversation(conv.id)}
                                    >
                                        {conv.title}
                                    </button>
                                    <button
                                        type="button"
                                        className="btn-link btn-link-danger history-delete-btn"
                                        onClick={() => deleteConversation(conv.id)}
                                        aria-label={`Delete ${conv.title}`}
                                    >
                                        Delete
                                    </button>
                                </div>
                            )
                        })}
                    </div>
                </div>
            )}

            {history.length === 0 ? (
                <p className="empty-state">Ask a question about your documents.</p>
            ) : (
                <div className="chat-thread">
                    {history.map((entry, index) => (
                        <div key={index} className="chat-turn">
                            <div className="msg-user">{entry.userQuestion}</div>
                            <div className="msg-assistant">
                                {entry.llmAnswer || (
                                    isLoading && index === history.length - 1
                                        ? <span className="msg-thinking">Thinking...</span>
                                        : ""
                                )}
                            </div>
                        </div>
                    ))}
                </div>
            )}

            {errorMessage && (
                <p className="status-line error">{errorMessage}</p>
            )}

            <form className="chat-form" onSubmit={(e) => askQuestion(e)}>
                <input
                    className="chat-input"
                    type="text"
                    placeholder="Ask a question..."
                    value={question}
                    onChange={(e) => setQuestion(e.target.value)}
                />
                <button className="btn btn-primary" type="submit" disabled={isLoading}>
                    {isLoading ? "..." : "Ask"}
                </button>
            </form>

            {sources.length > 0 && (
                <details className="sources-details">
                    <summary className="sources-summary">
                        Sources ({sources.length})
                    </summary>
                    <div className="sources-list">
                        {sources.map((chunk) => (
                            <div key={chunk.id} className="source-item">
                                <div className="source-meta">
                                    {chunk.metadata.pdfDocumentName} · p. {chunk.metadata.page_number} ·{" "}
                                    {chunk.score != null ? `${Math.round(chunk.score * 100)}% match` : "N/A"}
                                </div>
                                <p className="source-text">{chunk.text}</p>
                            </div>
                        ))}
                    </div>
                </details>
            )}
        </div>
    )
}

export default ChatBox
