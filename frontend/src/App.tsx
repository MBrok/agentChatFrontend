import { BrowserRouter, Route, Routes } from 'react-router-dom'
import { ConversationSidebar } from './features/history/ConversationSidebar'
import { ChatView } from './features/chat/ChatView'
import './App.css'

function App() {
  return (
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
  )
}

export default App
