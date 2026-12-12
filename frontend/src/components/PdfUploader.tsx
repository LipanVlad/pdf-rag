import { useState } from 'react'

interface DocumentUploadResponse {
    fileName: string;
    chunkCount: number;
    message: string;
}
interface PdfUploaderProps {
    onUploadSuccess: () => void;
}
function PdfUploader({ onUploadSuccess }: PdfUploaderProps) {
    const [selectedFile, setSelectedFile] = useState<File | null>(null)
    const [uploadStatus, setUploadStatus] = useState("")
    const [isUploading, setIsUploading] = useState(false)

    async function handleUpload() {
        setUploadStatus("")
        if (!selectedFile) return
        setIsUploading(true)
        const formData = new FormData()
        formData.append("file", selectedFile)
        try {
            const response = await fetch("http://localhost:8080/api/documents/upload", {
                method: "POST",
                body: formData
            })
            const data: DocumentUploadResponse = await response.json()
            if (!response.ok) {
                setUploadStatus("Error: " + data.message)
                return
            }
            setUploadStatus(data.message)
            onUploadSuccess()
        } catch (error) {
            console.error("[Upload] Network failure:", error)
            setUploadStatus("Could not reach the backend server.")
        } finally {
            setIsUploading(false)
        }
    }

    return (
        <section>
            <div className="section-head">
                <h2 className="section-title">Upload</h2>
            </div>

            <div className="upload-row">
                <input
                    className="file-input"
                    type="file"
                    accept="application/pdf"
                    onChange={(e) => setSelectedFile(e.target.files?.[0] || null)}
                />

                <button
                    className="btn btn-primary"
                    onClick={handleUpload}
                    disabled={!selectedFile || isUploading}
                >
                    {isUploading ? "Uploading..." : "Upload"}
                </button>
            </div>

            {uploadStatus && (
                <p className={`status-line${uploadStatus.startsWith("Error") || uploadStatus.startsWith("Could not") ? " error" : ""}`}>
                    {uploadStatus}
                </p>
            )}
        </section>
    )
}

export default PdfUploader