import { useSyncExternalStore } from 'react';
import type { QueryClient } from '@tanstack/react-query';
import { api, ApiError, type Schemas } from '../../api/client';
import {
  addWaiting,
  askToKeepPhoneCopy,
  onForget,
  readFromPhone,
  readWaiting,
  removeWaiting,
  saveOnPhone,
} from '../../offline/phone';
import { applyChange, applyChanges, type ListChange } from './changes';
import type { Shop, ShoppingList } from './api';

/**
 * The shopping list with poor signal. Every change to it is applied to the phone's copy at once, kept in a
 * queue on the phone, and sent when it can be: straight away, when the app opens, comes back to the front or
 * reconnects. Each change has its own id, so sending it twice does nothing more. Until the server has them,
 * waiting changes are shown on top of whatever list the server last sent.
 */

export const LIST_KEY = ['list'] as const;
export const SHOPS_KEY = ['shops'] as const;

type Finished = Schemas['Finished'];
type Queued = { seq: number; change: ListChange };

/** Most changes sent in one request; the server takes up to 500. */
const BATCH = 200;

let waiting: Queued[] = [];
let loading: Promise<void> | null = null;
const finished = new Map<string, Finished>();

/** Reads the queue kept on the phone, once, joining any changes made while it was being read. */
function load(): Promise<void> {
  loading ??= readWaiting<ListChange>().then((rows) => {
    const stored = new Set(rows.map((w) => w.seq));
    waiting = [...rows, ...waiting.filter((w) => !stored.has(w.seq))].sort((a, b) => a.seq - b.seq);
    lastSeq = Math.max(lastSeq, ...waiting.map((w) => w.seq));
  });
  return loading;
}

let lastSeq = 0;

/** Increasing, and later than anything stored before, so the queue stays in the order changes were made. */
function nextSeq(): number {
  lastSeq = Math.max(Date.now(), lastSeq + 1);
  return lastSeq;
}

// --- “No signal”

let noSignal = false;
const listeners = new Set<() => void>();

function setNoSignal(value: boolean) {
  if (noSignal === value) return;
  noSignal = value;
  listeners.forEach((l) => l());
}

/** True from a failed attempt to reach the server until one succeeds. */
export function useNoSignal(): boolean {
  return useSyncExternalStore(
    (l) => {
      listeners.add(l);
      return () => listeners.delete(l);
    },
    () => noSignal,
  );
}

onForget(() => {
  waiting = [];
  loading = null;
  finished.clear();
  setNoSignal(false);
});

const shopsIn = (queryClient: QueryClient) => queryClient.getQueryData<Shop[]>(SHOPS_KEY) ?? [];

const isNoSignal = (e: unknown) => e instanceof ApiError && e.status === 0;

// --- reading

/**
 * The list from the server, saved as the phone's copy. With no signal, the phone's copy. Either way, with the
 * changes still waiting on top.
 */
export async function fetchList(queryClient: QueryClient): Promise<ShoppingList> {
  await load();
  let list: ShoppingList;
  try {
    list = await api<ShoppingList>('GET', '/api/list');
  } catch (e) {
    const saved = isNoSignal(e) ? await readFromPhone<ShoppingList>('list') : undefined;
    if (!saved) throw e;
    setNoSignal(true);
    return applyChanges(saved, waiting.map((w) => w.change), shopsIn(queryClient));
  }
  void saveOnPhone('list', list);
  if (waiting.length) void sendWaiting(queryClient);
  else setNoSignal(false);
  return applyChanges(list, waiting.map((w) => w.change), shopsIn(queryClient));
}

/** The shops, saved on the phone so the list can be grouped and moved with no signal. */
export async function fetchShops(): Promise<Shop[]> {
  try {
    const shops = await api<Shop[]>('GET', '/api/shops');
    void saveOnPhone('shops', shops);
    return shops;
  } catch (e) {
    const saved = isNoSignal(e) ? await readFromPhone<Shop[]>('shops') : undefined;
    if (!saved) throw e;
    return saved;
  }
}

/** A list the server sent after some other change, such as adding a recipe. */
export function serverList(queryClient: QueryClient, list: ShoppingList): ShoppingList {
  void saveOnPhone('list', list);
  const shown = applyChanges(list, waiting.map((w) => w.change), shopsIn(queryClient));
  queryClient.setQueryData(LIST_KEY, shown);
  return shown;
}

export function serverShops(queryClient: QueryClient, shops: Shop[]) {
  void saveOnPhone('shops', shops);
  queryClient.setQueryData(SHOPS_KEY, shops);
}

// --- changing

type NewChange = Omit<ListChange, 'changeId' | 'at'>;

/** Shows the change at once, keeps it on the phone, and tries to send it. */
export async function changeList(queryClient: QueryClient, change: NewChange): Promise<ListChange> {
  const full: ListChange = { ...change, changeId: crypto.randomUUID(), at: new Date().toISOString() };
  const seq = nextSeq();
  waiting.push({ seq, change: full });
  queryClient.setQueryData<ShoppingList>(LIST_KEY, (list) => list && applyChange(list, full, shopsIn(queryClient)));
  await addWaiting(seq, full);
  void sendWaiting(queryClient);
  return full;
}

/** The server's answer to a finish change, once it has been sent. */
export function finishedFor(changeId: string): Finished | undefined {
  return finished.get(changeId);
}

/** An item added on this phone that the server hasn't seen yet. */
export function addedHere(itemId: string): boolean {
  return waiting.some((w) => w.change.type === 'add' && w.change.itemId === itemId);
}

export function waitingCount(): number {
  return waiting.length;
}

let sending: Promise<void> | null = null;
let again = false;

/** Sends what is waiting, one request at a time. Resolves when the queue is empty or can't be sent now. */
export function sendWaiting(queryClient: QueryClient): Promise<void> {
  if (sending) {
    again = true;
    return sending;
  }
  sending = (async () => {
    try {
      do {
        again = false;
        await sendOnce(queryClient);
      } while (again);
    } finally {
      sending = null;
    }
  })();
  return sending;
}

async function sendOnce(queryClient: QueryClient) {
  await load();
  if (!waiting.length) return;
  const batch = waiting.slice(0, BATCH);
  let result: Schemas['ChangesResult'];
  try {
    result = await api<Schemas['ChangesResult']>('POST', '/api/list/changes', { changes: batch.map((w) => w.change) });
  } catch (e) {
    if (isNoSignal(e)) setNoSignal(true);
    // A malformed batch would never be taken, so it is dropped. Anything else, such as being signed out or the
    // server being down, keeps the changes for next time.
    else if (e instanceof ApiError && e.status === 400) await dropped(batch);
    return;
  }
  await dropped(batch);
  result.finished.forEach((f) => finished.set(f.changeId, f));
  setNoSignal(false);
  serverList(queryClient, result.list);
  if (waiting.length) again = true;
  if (batch.some((w) => w.change.type !== 'tick' && w.change.type !== 'move')) {
    // Recipes show what is on the list and in the cupboard.
    await Promise.all(
      [['recipes'], ['recipe'], ['cupboard'], ['help']].map((queryKey) => queryClient.invalidateQueries({ queryKey })),
    );
  }
}

async function dropped(batch: Queued[]) {
  const sent = new Set(batch.map((w) => w.seq));
  waiting = waiting.filter((w) => !sent.has(w.seq));
  await removeWaiting([...sent]);
}

/** Sends waiting changes when the app comes back to the front or reconnects, then refreshes the list. */
export function startSync(queryClient: QueryClient): () => void {
  const refresh = () => {
    void sendWaiting(queryClient).then(() => queryClient.invalidateQueries({ queryKey: LIST_KEY }));
  };
  const visible = () => {
    if (document.visibilityState === 'visible') refresh();
  };
  const offline = () => setNoSignal(true);
  window.addEventListener('online', refresh);
  window.addEventListener('offline', offline);
  document.addEventListener('visibilitychange', visible);
  void sendWaiting(queryClient);
  void askToKeepPhoneCopy();
  return () => {
    window.removeEventListener('online', refresh);
    window.removeEventListener('offline', offline);
    document.removeEventListener('visibilitychange', visible);
  };
}
