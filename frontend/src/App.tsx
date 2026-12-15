import { Link, Route, Routes } from 'react-router-dom';
import { ApprovalPage } from './pages/ApprovalPage';
import { CasePage } from './pages/CasePage';
import { HomePage } from './pages/HomePage';
import { NotFoundPage } from './pages/NotFoundPage';

export function App() {
  return (
    <>
      <header className="app-header">
        <Link to="/">Dispute Resolver</Link>
      </header>
      <main className="app-main">
        <Routes>
          <Route path="/" element={<HomePage />} />
          <Route path="/disputes/:disputeId" element={<CasePage />} />
          <Route path="/disputes/:disputeId/approvals/:approvalId" element={<ApprovalPage />} />
          <Route path="*" element={<NotFoundPage />} />
        </Routes>
      </main>
    </>
  );
}
