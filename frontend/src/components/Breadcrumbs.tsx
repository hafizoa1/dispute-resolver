import { Link } from 'react-router-dom';

export interface Crumb {
  label: string;
  // Omitted for the current page, which is shown but not linked.
  to?: string;
}

export function Breadcrumbs({ crumbs }: { crumbs: Crumb[] }) {
  return (
    <nav aria-label="Breadcrumb" className="breadcrumbs">
      <ol>
        {crumbs.map(({ label, to }) => (
          <li key={label}>
            <CrumbLink label={label} to={to} />
          </li>
        ))}
      </ol>
    </nav>
  );
}

function CrumbLink({ label, to }: Crumb) {
  if (!to) {
    return <span aria-current="page">{label}</span>;
  }
  return <Link to={to}>{label}</Link>;
}
