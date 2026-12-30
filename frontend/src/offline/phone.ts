import Dexie, { type Table } from 'dexie';

/**
 * The phone's own copy of what the app needs with no signal: who is signed in, the shopping list, the shops,
 * and list changes waiting to be sent. Kept in IndexedDB, and cleared on signing out or when another account
 * signs in on the same phone. Where IndexedDB isn't available, such as some private windows, the app works as
 * before, online only.
 */
type Saved = { key: string; value: unknown };
/** seq orders the queue. It is made on the phone, so a change joins the queue before it is stored. */
export type Waiting<T> = { seq: number; change: T };

class PhoneDb extends Dexie {
  saved!: Table<Saved, string>;
  waiting!: Table<Waiting<unknown>, number>;

  constructor() {
    super('recipes');
    this.version(1).stores({ saved: 'key', waiting: 'seq' });
  }
}

const db = new PhoneDb();

export type SavedKey = 'owner' | 'me' | 'list' | 'shops';

export async function readFromPhone<T>(key: SavedKey): Promise<T | undefined> {
  try {
    return (await db.saved.get(key))?.value as T | undefined;
  } catch {
    return undefined;
  }
}

export async function saveOnPhone(key: SavedKey, value: unknown): Promise<void> {
  try {
    await db.saved.put({ key, value });
  } catch {
    // Nowhere to keep it: the app still works while there is signal.
  }
}

/** Waiting changes, oldest first. */
export async function readWaiting<T>(): Promise<Waiting<T>[]> {
  try {
    return (await db.waiting.orderBy('seq').toArray()) as Waiting<T>[];
  } catch {
    return [];
  }
}

/** With no IndexedDB the change is kept in memory only, until the app closes. */
export async function addWaiting(seq: number, change: unknown): Promise<void> {
  try {
    await db.waiting.put({ seq, change });
  } catch {
    // Kept in memory.
  }
}

export async function removeWaiting(seqs: number[]): Promise<void> {
  try {
    await db.waiting.bulkDelete(seqs);
  } catch {
    // Already gone with the database.
  }
}

const forgetters = new Set<() => void>();

/** Run when the phone's copy is cleared, so anything held in memory is cleared too. */
export function onForget(fn: () => void): () => void {
  forgetters.add(fn);
  return () => forgetters.delete(fn);
}

export async function forgetPhoneCopy(): Promise<void> {
  forgetters.forEach((fn) => fn());
  try {
    await db.transaction('rw', db.saved, db.waiting, async () => {
      await db.saved.clear();
      await db.waiting.clear();
    });
  } catch {
    // Nothing kept.
  }
}

/** The phone's copy belongs to one account. Another signing in starts from nothing. */
export async function rememberOwner(email: string | undefined): Promise<void> {
  const owner = (email ?? '').toLowerCase();
  const before = await readFromPhone<string>('owner');
  if (before === owner) return;
  await forgetPhoneCopy();
  await saveOnPhone('owner', owner);
}

/**
 * Asks the browser not to clear the phone's copy when space runs low, which it may otherwise do to sites
 * not used for a while. Browsers may say no; the app works either way.
 */
export async function askToKeepPhoneCopy(): Promise<void> {
  try {
    if (navigator.storage?.persist && !(await navigator.storage.persisted())) await navigator.storage.persist();
  } catch {
    // Not supported.
  }
}
