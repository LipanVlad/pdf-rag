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

function ChatBox() {
    const [question, setQuestion] = useState("")
    const [history, setHistory] = useState<ChatEntry[]>([])
    const [errorMessage, setErrorMessage] = useState("")
    const [isLoading, setIsLoading] = useState(false)
    const [sources, setSources] = useState<SourceChunk[]>([])
    const [documents, setDocuments] = useState<PdfDocumentResponse[]>([])
    const [selectedDocIds, setSelectedDocIds] = useState<number[]>([])
    const [conversationId, setConversationId] = useState(() => crypto.randomUUID())
    const abortControllerRef = useRef<AbortController | null>(null)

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
                <button type={"button"} onClick={startNewChat}>New Chat</button>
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
