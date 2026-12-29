import { Link } from 'react-router';
import { Icon } from '../../app/icons';

export function RecipesPage() {
  return (
    <div className="page">
      <div className="page-head">
        <h1 className="page-title">
          <span className="phone-only">Recipes</span>
          <span className="wide-only">What are you cooking?</span>
        </h1>
        <Link to="/settings" className="icon-button phone-only" aria-label="Settings">
          <Icon name="settings" size={22} />
        </Link>
      </div>
      <p className="muted">Recipes arrive in milestone 3.</p>
    </div>
  );
}
