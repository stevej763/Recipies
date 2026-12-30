import { useQuery } from '@tanstack/react-query';
import { api, type Schemas } from '../../api/client';

export type AiStatus = Schemas['AiStatusView'];

/** Whether AI ideas and photo reading can be used now. With no key on the server, every AI control is hidden. */
export function useAi() {
  return useQuery({
    queryKey: ['ai'],
    queryFn: () => api<AiStatus>('GET', '/api/ai'),
    staleTime: 60_000,
  });
}

/** As the server words it: "It starts again on 1 January." The allowance runs by calendar month, in UTC. */
export function limitMessage(status: AiStatus) {
  const [year, month, day] = status.resetsOn.split('-').map(Number) as [number, number, number];
  const date = new Intl.DateTimeFormat('en-GB', { day: 'numeric', month: 'long', timeZone: 'UTC' }).format(
    new Date(Date.UTC(year, month - 1, day)),
  );
  return `This month’s AI allowance has been used up. It starts again on ${date}.`;
}
