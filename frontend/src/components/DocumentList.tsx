import { useState, useEffect } from 'react'

interface PdfDocumentResponse {
    id: number;
    fileName: string;
    fileSize: number;
    uploadTimestamp: string;
    chunkCount: number;
}
interface DocumentListProps {
    refreshList: number;
}

function DocumentList({ refreshList }: DocumentListProps) {
    const [documents, setDocuments] = useState<PdfDocumentResponse[]>([])
    const [responseMessage, setResponseMessage] = useState<string>("")
    const [previewDoc, setPreviewDoc] = useState<PdfDocumentResponse | null>(null)

    function getContentUrl(docId: number) {
        return `http://localhost:8080/api/documents/${docId}/content`
    }

    async function loadDocuments() {
        setResponseMessage("")
        try {
            const response = await fetch("http://localhost:8080/api/documents")
            if (!response.ok) {
                setResponseMessage("Error: Could not load documents")
                return
            }
            const data: PdfDocumentResponse[] = await response.json()
            setDocuments(data)
        } catch (error) {
            setResponseMessage("Error: Could not reach the backend")
            console.error("Load failed: ", error)
            return
        }
    }

    useEffect(() => {
        loadDocuments()
    }, [refreshList])

    useEffect(() => {
        if (!responseMessage) return
        const timer = setTimeout(() => setResponseMessage(""), 3000)
        return () => clearTimeout(timer)
    }, [responseMessage])

    useEffect(() => {
        if (!previewDoc) return
        function handleKeyDown(e: KeyboardEvent) {
            if (e.key === "Escape") {
                setPreviewDoc(null)
            }
        }
        window.addEventListener("keydown", handleKeyDown)
        return () => window.removeEventListener("keydown", handleKeyDown)
    }, [previewDoc])

    async function deleteDoc(deletedDocId: number) {
        setResponseMessage("")
        try {
            const response = await fetch("http://localhost:8080/api/documents/" + deletedDocId, {
                method: "DELETE"
            })
            const data: string = await response.text();
            if (!response.ok) {
                setResponseMessage("Error: File could not be deleted")
                return
            }
            setResponseMessage(data)
            setDocuments(documents.filter((doc) => {
                return doc.id !== deletedDocId
            }))
            if (previewDoc?.id === deletedDocId) {
                setPreviewDoc(null)
            }
        } catch (error) {
            console.error("[Chat] Network failure:", error)
            setResponseMessage("Error: Could not reach the backend")
        }
    }
    function formatFileSize(bytes: number) {
        if (bytes < 1024) return `${bytes} B`
        if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
        return `${(bytes / (1024 * 1024)).toFixed(1)} MB`
    }

    return (
        <section>
            <div className="section-head">
                <h2 className="section-title">Documents</h2>
                <span className="muted">{documents.length}</span>
            </div>

            {documents.length === 0 ? (
                <p className="empty-state">No PDFs uploaded yet.</p>
            ) : (
                <div className="doc-list">
                    {documents.map((doc) => (
                        <div key={doc.id} className="doc-row">
                            <div className="doc-info">
                                <button
                                    type="button"
                                    className="doc-name-btn"
                                    onClick={() => setPreviewDoc(doc)}
                                >
                                    {doc.fileName}
                                </button>
                                <span className="doc-meta">
                                    {formatFileSize(doc.fileSize)} · {doc.chunkCount} chunks
                                </span>
                            </div>
                            <button className="btn-link btn-link-danger" onClick={() => deleteDoc(doc.id)}>
                                Delete
                            </button>
                        </div>
                    ))}
                </div>
            )}

            {responseMessage && (
                <p className={`status-line${responseMessage.startsWith("Error") ? " error" : ""}`}>
                    {responseMessage}
                </p>
            )}

            {previewDoc && (
                <div
                    className="modal-backdrop"
                    role="dialog"
                    aria-modal="true"
                    aria-label={previewDoc.fileName}
                    onClick={() => setPreviewDoc(null)}
                >
                    <div className="modal-box" onClick={(e) => e.stopPropagation()}>
                        <div className="modal-header">
                            <span className="modal-title">{previewDoc.fileName}</span>
                            <div className="modal-actions">
                                <a
                                    className="btn-link"
                                    href={getContentUrl(previewDoc.id)}
                                    target="_blank"
                                    rel="noopener noreferrer"
                                >
                                    Open in new tab
                                </a>
                                <button
                                    type="button"
                                    className="btn-link"
                                    onClick={() => setPreviewDoc(null)}
                                >
                                    Close
                                </button>
                            </div>
                        </div>
                        <iframe
                            className="pdf-frame"
                            src={getContentUrl(previewDoc.id)}
                            title={previewDoc.fileName}
                        />
                    </div>
                </div>
            )}
        </section>
    )
}
export default DocumentList
