import { SessionPanel } from '../auth/SessionPanel'

/**
 * The top bar: sidebar toggle, product name, identity.
 *
 * Identity moved here from the sidebar because it belongs to the session, not
 * to the list of conversations — and because it must stay reachable when the
 * sidebar is collapsed.
 */
export function AppHeader({
  collapsed,
  onToggle,
}: {
  collapsed: boolean
  onToggle: () => void
}) {
  return (
    <header className="app-header">
      <button
        type="button"
        className="icon-button"
        onClick={onToggle}
        aria-label={collapsed ? 'Menü ausklappen' : 'Menü einklappen'}
        title={collapsed ? 'Menü ausklappen' : 'Menü einklappen'}
      >
        <span aria-hidden="true">{collapsed ? '›' : '‹'}</span>
      </button>

      <span className="wordmark">ChatFrontend</span>

      <div className="header-spacer" />

      <SessionPanel />
    </header>
  )
}
