import { useEffect, useRef, useState, type PointerEvent } from 'react';
import { Link, Navigate, useNavigate } from 'react-router';
import { useQueryClient } from '@tanstack/react-query';
import { ApiError } from '../../api/client';
import { Icon } from '../../app/icons';
import { FormError } from '../../components/forms';
import { canTurn, PhotoProblem, preparePhoto } from '../cooking/resize';
import { discardImport, importPhoto, readPhoto, type ImportDraft, type PhotoBox } from './api';
import { forgetPickedPhoto, pickedPhoto } from './pickedPhoto';
import './MarkPhotoPage.css';

const TITLES = ['Mark the ingredients', 'Now mark the method', 'Ready to read'];
const HELP = [
  'Drag a box round the ingredients list.',
  'Drag a box round the method, or read the ingredients on their own.',
  'Check that both boxes cover all the text.',
];

/** Boxes are kept in percent of the photo, as drawn. The server is sent fractions. */
type Box = { x: number; y: number; w: number; h: number };

/**
 * Before reading, the user drags one box round the ingredients and an optional one round the method,
 * which keeps two-column pages apart. “Use the whole photo” skips the boxes.
 */
export function MarkPhotoPage() {
  const file = pickedPhoto();
  if (!file) return <Navigate to="/recipes/new" replace />;
  return <Marking file={file} />;
}

function Marking({ file }: { file: File }) {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [turns, setTurns] = useState(0);
  const [photo, setPhoto] = useState<{ blob: Blob; url: string } | null>(null);
  const [problem, setProblem] = useState<string>();
  const [boxes, setBoxes] = useState<Box[]>([]);
  const [drag, setDrag] = useState<Box | null>(null);
  const [reading, setReading] = useState(false);
  const from = useRef<[number, number] | null>(null);
  const area = useRef<HTMLDivElement>(null);
  const cancelled = useRef(false);
  // Uploaded but not read yet, so a second try doesn't send it again.
  const draft = useRef<ImportDraft | null>(null);

  useEffect(() => {
    let current = true;
    let url: string | null = null;
    preparePhoto(file, turns)
      .then((blob) => {
        if (!current) return;
        url = URL.createObjectURL(blob);
        setPhoto({ blob, url });
      })
      .catch((e) => current && setProblem(e instanceof PhotoProblem ? e.message : 'Couldn’t open that photo.'));
    return () => {
      current = false;
      if (url) URL.revokeObjectURL(url);
    };
  }, [file, turns]);

  // A draft left unread when leaving this screen is thrown away, with its photo.
  useEffect(() => {
    cancelled.current = false;
    return () => {
      cancelled.current = true;
      if (draft.current) void discardImport(queryClient, draft.current.id).catch(() => {});
    };
  }, [queryClient]);

  function at(event: PointerEvent): [number, number] {
    const rect = area.current!.getBoundingClientRect();
    const clamp = (n: number) => Math.min(100, Math.max(0, n));
    return [clamp(((event.clientX - rect.left) / rect.width) * 100), clamp(((event.clientY - rect.top) / rect.height) * 100)];
  }

  function start(event: PointerEvent) {
    if (boxes.length > 1 || reading) return;
    const p = at(event);
    try {
      event.currentTarget.setPointerCapture(event.pointerId);
    } catch {
      // Not every pointer can be captured.
    }
    from.current = p;
    setDrag({ x: p[0], y: p[1], w: 0, h: 0 });
  }

  function move(event: PointerEvent) {
    const o = from.current;
    if (!o) return;
    const p = at(event);
    setDrag({ x: Math.min(p[0], o[0]), y: Math.min(p[1], o[1]), w: Math.abs(p[0] - o[0]), h: Math.abs(p[1] - o[1]) });
  }

  function end() {
    from.current = null;
    // A tap, or a box too small to hold a line, is ignored.
    if (drag && drag.w > 4 && drag.h > 3) setBoxes((all) => [...all, drag]);
    setDrag(null);
  }

  async function read(withBoxes: Box[]) {
    if (!photo) return;
    setReading(true);
    setProblem(undefined);
    try {
      if (!draft.current) {
        const made = await importPhoto(photo.blob);
        if (cancelled.current) {
          // Cancelled while it was on its way: throw it away, with its photo.
          void discardImport(queryClient, made.id).catch(() => {});
          return;
        }
        draft.current = made;
      }
      const sent: PhotoBox[] = withBoxes.map((b) => ({ x: b.x / 100, y: b.y / 100, width: b.w / 100, height: b.h / 100 }));
      const read = await readPhoto(draft.current.id, sent);
      if (cancelled.current) return;
      draft.current = null; // it's the check screen's now
      queryClient.setQueryData(['import', read.id], read);
      forgetPickedPhoto();
      await navigate(`/imports/${read.id}`, { replace: true });
    } catch (e) {
      if (cancelled.current) return;
      setProblem(e instanceof ApiError ? e.message : 'Something went wrong. Try again.');
      setReading(false);
    }
  }

  function cancel() {
    // Whatever was sent is discarded on leaving; a reply still on its way is ignored.
    cancelled.current = true;
    forgetPickedPhoto();
    void navigate('/recipes/new');
  }

  const shown = [...boxes, ...(drag ? [drag] : [])];
  return (
    <div className="mark-photo">
      <div>
        <Link to="/recipes/new" className="back-link" onClick={() => forgetPickedPhoto()}>
          <Icon name="back" size={22} />
          Add a recipe
        </Link>
        <h1 className="page-title">{reading ? 'Reading your photo' : TITLES[boxes.length]}</h1>
        <p className="muted mark-help">{reading ? 'This takes a few seconds.' : HELP[boxes.length]}</p>
        {!reading && boxes.length === 0 && (
          <p className="muted mark-help">Reading sends the photo, and nothing else, to the AI service.</p>
        )}
      </div>

      <div
        ref={area}
        className={`mark-area${reading ? ' mark-area-reading' : ''}`}
        onPointerDown={start}
        onPointerMove={move}
        onPointerUp={end}
        onPointerCancel={end}
      >
        {photo ? (
          <img src={photo.url} alt="The photo you took of the recipe" draggable={false} className="mark-photo-img" />
        ) : (
          <div className="mark-photo-loading skeleton" />
        )}
        {shown.map((b, i) => (
          <div
            key={i}
            className={`mark-box ${i ? 'mark-box-method' : 'mark-box-ingredients'}`}
            style={{ left: `${b.x}%`, top: `${b.y}%`, width: `${b.w}%`, height: `${b.h}%` }}
          >
            <span className={`mark-box-label${b.y + b.h > 90 ? ' mark-box-label-inside' : ''}`}>
              {i ? 'Method' : 'Ingredients'}
            </span>
          </div>
        ))}
      </div>

      <FormError message={problem} />
      {reading ? (
        <div className="mark-actions">
          <p role="status" className="visually-hidden">
            Reading your photo
          </p>
          <button type="button" className="button button-secondary" onClick={cancel}>
            Cancel
          </button>
        </div>
      ) : (
        <div className="mark-actions">
          {boxes.length > 0 && (
            <button type="button" className="button button-primary" disabled={!photo} onClick={() => void read(boxes)}>
              {boxes.length > 1 ? 'Read the recipe' : 'Read just the ingredients'}
            </button>
          )}
          {boxes.length > 0 && (
            <button type="button" className="link-button" onClick={() => setBoxes((all) => all.slice(0, -1))}>
              Undo last box
            </button>
          )}
          {boxes.length === 0 && (
            <button type="button" className="button button-secondary" disabled={!photo} onClick={() => void read([])}>
              Use the whole photo
            </button>
          )}
          {boxes.length === 0 && canTurn() && (
            <button
              type="button"
              className="link-button"
              disabled={!photo}
              onClick={() => {
                // A new upload for the turned photo.
                if (draft.current) void discardImport(queryClient, draft.current.id).catch(() => {});
                draft.current = null;
                setTurns((t) => t + 1);
              }}
            >
              Turn the photo
            </button>
          )}
        </div>
      )}
    </div>
  );
}
