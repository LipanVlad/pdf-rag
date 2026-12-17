import { useState } from 'react'
import { BrowserRouter, Routes, Route, NavLink, Link } from 'react-router-dom'
import PdfUploader from './components/PdfUploader'
import ChatBox from './components/ChatBox'
import DocumentList from './components/DocumentList'

function App() {
    const [refreshList, setRefreshList] = useState(0)

    return (
        <BrowserRouter>
            <div className="app-shell">
                <header className="app-header">
                    <Link to="/" className="app-title">pdf-rag</Link>
                    <nav className="app-nav">
                        <NavLink to="/" end className={({ isActive }) => isActive ? "nav-link active" : "nav-link"}>
                            Documents
                        </NavLink>
                        <NavLink to="/chat" className={({ isActive }) => isActive ? "nav-link active" : "nav-link"}>
                            Chat
                        </NavLink>
                    </nav>
                </header>

                <main>
                    <Routes>
                        <Route
                            path="/"
                            element={
                                <div className="page-stack">
                                    <PdfUploader onUploadSuccess={() => setRefreshList(refreshList + 1)} />
                                    <DocumentList refreshList={refreshList} />
                                </div>
                            }
                        />

                        <Route
                            path="/chat"
                            element={<ChatBox />}
                        />
                    </Routes>
                </main>
            </div>
        </BrowserRouter>
    )
}

export default App