import { BrowserRouter, Route, Routes } from 'react-router-dom'
import { ConversationSidebar } from './features/history/ConversationSidebar'
import { ChatView } from './features/chat/ChatView'
import { ModelKeyProvider } from './features/auth/ModelKeyContext'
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
            </Routes>
          </main>
        </div>
      </BrowserRouter>
    </ModelKeyProvider>
  )
}

export default App
