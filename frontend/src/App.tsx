import { Link, Route, Routes } from 'react-router-dom';
import { ApprovalPage } from './pages/ApprovalPage';
import { CasePage } from './pages/CasePage';
import { InboxPage } from './pages/InboxPage';
import { NotFoundPage } from './pages/NotFoundPage';
import { SimulatorPage } from './pages/SimulatorPage';

export function App() {
  return (
    <>
      <header className="app-header row">
        <Link to="/">Dispute Resolver</Link>
        <Link to="/simulator" className="hint">Simulator (demo)</Link>
      </header>
      <main className="app-main">
        <Routes>
          <Route path="/" element={<InboxPage />} />
          <Route path="/simulator" element={<SimulatorPage />} />
          <Route path="/disputes/:disputeId" element={<CasePage />} />
          <Route path="/disputes/:disputeId/approvals/:approvalId" element={<ApprovalPage />} />
          <Route path="*" element={<NotFoundPage />} />
        </Routes>
      </main>
    </>
  );
}
