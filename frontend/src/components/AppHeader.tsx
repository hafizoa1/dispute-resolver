import { Link, useLocation } from 'react-router-dom';

interface Section {
  label: string;
  to: string;
  // Which paths belong to this section; case and approval pages belong to Disputes.
  owns: (pathname: string) => boolean;
}

const SECTIONS: Section[] = [
  { label: 'Disputes', to: '/', owns: (pathname) => pathname === '/' || pathname.startsWith('/disputes/') },
  { label: 'Simulator (demo)', to: '/simulator', owns: (pathname) => pathname.startsWith('/simulator') },
];

export function AppHeader() {
  const { pathname } = useLocation();

  return (
    <header className="app-header">
      <Link to="/" className="app-name">Dispute Resolver</Link>
      <nav aria-label="Main">
        {SECTIONS.map(({ label, to, owns }) => (
          <Link key={to} to={to} aria-current={currentPage(owns(pathname))}>{label}</Link>
        ))}
      </nav>
    </header>
  );
}

function currentPage(isCurrent: boolean): 'page' | undefined {
  if (isCurrent) {
    return 'page';
  }
  return undefined;
}
