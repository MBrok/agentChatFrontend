import { useState } from 'react'
import { BrowserRouter, Route, Routes } from 'react-router-dom'
import { ConversationSidebar } from './features/history/ConversationSidebar'
import { AppHeader } from './features/shell/AppHeader'
import { ChatView } from './features/chat/ChatView'
import { ModelKeyProvider } from './features/auth/ModelKeyContext'
import { SessionProvider } from './features/auth/SessionContext'
import { McpSettingsPage } from './features/settings/McpSettingsPage'
import { ModelProfilePage } from './features/settings/ModelProfilePage'
import { ModelBaseSettingsPage } from './features/settings/ModelBaseSettingsPage'
import { A2aAgentPage } from './features/settings/A2aAgentPage'
import './App.css'

const COLLAPSE_KEY = 'sidebar-collapsed'

function App() {
  // Persisted because it is a workspace preference, not session state — and
  // unlike the model key, there is nothing sensitive about it.
  const [collapsed, setCollapsed] = useState(
    () => localStorage.getItem(COLLAPSE_KEY) === 'true',
  )

  const toggle = () => {
    setCollapsed((current) => {
      localStorage.setItem(COLLAPSE_KEY, String(!current))
      return !current
    })
  }

  return (
    <ModelKeyProvider>
      <SessionProvider>
      <BrowserRouter>
        <div className={collapsed ? 'shell collapsed' : 'shell'}>
          <AppHeader collapsed={collapsed} onToggle={toggle} />
          <div className="layout">
          <ConversationSidebar />
          <main>
            <Routes>
              <Route path="/" element={<ChatView />} />
              <Route path="/c/:id" element={<ChatView />} />
              <Route path="/settings/mcp" element={<McpSettingsPage />} />
              <Route path="/settings/model" element={<ModelBaseSettingsPage />} />
              <Route path="/settings/agents" element={<A2aAgentPage />} />
              <Route path="/settings/models" element={<ModelProfilePage />} />
            </Routes>
          </main>
          </div>
        </div>
      </BrowserRouter>
      </SessionProvider>
    </ModelKeyProvider>
  )
}

export default App
