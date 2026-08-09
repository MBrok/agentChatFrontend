import { BrowserRouter, Route, Routes } from 'react-router-dom'
import { ConversationSidebar } from './features/history/ConversationSidebar'
import { ChatView } from './features/chat/ChatView'
import { ModelKeyProvider } from './features/auth/ModelKeyContext'
import { McpSettingsPage } from './features/settings/McpSettingsPage'
import { ModelProfilePage } from './features/settings/ModelProfilePage'
import './App.css'

function App() {
  return (
    <ModelKeyProvider>
      <BrowserRouter>
        <div className="layout">
          <ConversationSidebar />
          <main>
            <Routes>
              <Route path="/" element={<ChatView />} />
              <Route path="/c/:id" element={<ChatView />} />
              <Route path="/settings/mcp" element={<McpSettingsPage />} />
              <Route path="/settings/models" element={<ModelProfilePage />} />
            </Routes>
          </main>
        </div>
      </BrowserRouter>
    </ModelKeyProvider>
  )
}

export default App
