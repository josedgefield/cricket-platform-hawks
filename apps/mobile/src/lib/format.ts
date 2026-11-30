// Pure helpers (no React, no imports) so they can be unit-tested with `node --test`.

/** A rate from the API. `reported` means it is the source's own figure, not ours. */
export type Rate = { value: number | null; reported: boolean };

/** Missing is shown as an em dash, never as 0. */
export function num(value: number | null | undefined): string {
  return value === null || value === undefined ? '—' : String(value);
}

/** Rates to two decimals; a source-published rate is marked with †. */
export function rate(r: Rate | null | undefined): string {
  if (!r || r.value === null || r.value === undefined) {
    return '—';
  }
  return r.value.toFixed(2) + (r.reported ? '†' : '');
}

/**
 * Marks a figure with ‡ when it rests on a count we recovered from the source's published rate
 * (see docs/06). Unknown figures stay a plain dash.
 */
export function recoveredMark(text: string, recovered: boolean): string {
  return recovered && text !== '—' ? text + '‡' : text;
}

/**
 * When a category total covers only some of a player's sources, says which (e.g. "SCA only"),
 * so a reader doesn't take it for the all-sources figure. Null when it covers them all.
 */
export function coverageNote(sources: string[], covered: string[] | null | undefined,
                             label: (source: string) => string): string | null {
  if (!covered || covered.length === 0 || covered.length >= sources.length) {
    return null;
  }
  return covered.map(label).join(' + ') + ' only';
}

/** Whole cents to Singapore dollars: 123450 → "S$1,234.50". Money is never rounded or shown without cents. */
export function money(cents: number | null | undefined): string {
  if (cents === null || cents === undefined) {
    return '—';
  }
  const abs = Math.abs(Math.round(cents));
  const dollars = Math.floor(abs / 100).toString().replace(/\B(?=(\d{3})+(?!\d))/g, ',');
  return `${cents < 0 ? '-' : ''}S$${dollars}.${String(abs % 100).padStart(2, '0')}`;
}

/**
 * What someone typed as an amount ("25", "25.5", "S$1,250.00") to whole cents, or null if it
 * isn't a positive amount with at most two decimals. Text maths, so no floating-point drift.
 */
export function parseCents(input: string): number | null {
  const text = input.trim().replace(/^S?\$/i, '').replace(/,/g, '').trim();
  const match = /^(\d{1,7})(?:\.(\d{1,2}))?$/.exec(text);
  if (!match) {
    return null;
  }
  const cents = Number(match[1]) * 100 + Number((match[2] ?? '').padEnd(2, '0'));
  return cents > 0 ? cents : null;
}

const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];

/** "2026-11-16" (or a full timestamp) → "16 Nov 2026", without time-zone shifts. */
export function shortDate(iso: string | null | undefined): string {
  const match = /^(\d{4})-(\d{2})-(\d{2})/.exec(iso ?? '');
  if (!match) {
    return '—';
  }
  return `${Number(match[3])} ${MONTHS[Number(match[2]) - 1] ?? '?'} ${match[1]}`;
}

const DAYS = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];

/** "2026-12-05" → "Sat 5 Dec 2026". The weekday is worked out from the date alone. */
export function dayDate(iso: string | null | undefined): string {
  const match = /^(\d{4})-(\d{2})-(\d{2})/.exec(iso ?? '');
  if (!match) {
    return '—';
  }
  const day = new Date(Date.UTC(Number(match[1]), Number(match[2]) - 1, Number(match[3]))).getUTCDay();
  return `${DAYS[day]} ${shortDate(iso)}`;
}

/** True for a time written HH:MM (24-hour). */
export function isTime(text: string): boolean {
  return /^([01]\d|2[0-3]):[0-5]\d$/.test(text.trim());
}

/** True for a real calendar date written YYYY-MM-DD. */
export function isIsoDate(text: string): boolean {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(text.trim());
  if (!match) {
    return false;
  }
  const d = new Date(Date.UTC(Number(match[1]), Number(match[2]) - 1, Number(match[3])));
  return d.getUTCMonth() === Number(match[2]) - 1 && d.getUTCDate() === Number(match[3]);
}

/** "3 hours ago", "2 days ago"; "Never" for null. */
export function relativeTime(iso: string | null | undefined, now: Date = new Date()): string {
  if (!iso) {
    return 'Never';
  }
  const then = new Date(iso);
  if (Number.isNaN(then.getTime())) {
    return 'Unknown';
  }
  const seconds = Math.max(0, Math.round((now.getTime() - then.getTime()) / 1000));
  const units: [number, string][] = [
    [60 * 60 * 24 * 365, 'year'],
    [60 * 60 * 24 * 30, 'month'],
    [60 * 60 * 24, 'day'],
    [60 * 60, 'hour'],
    [60, 'minute'],
  ];
  for (const [size, name] of units) {
    if (seconds >= size) {
      const n = Math.floor(seconds / size);
      return `${n} ${name}${n === 1 ? '' : 's'} ago`;
    }
  }
  return 'just now';
}

/**
 * Sort descending by a numeric key with unknown values last, then by name,
 * so "—" rows never appear above real figures.
 */
export function byDescNullsLast<T>(get: (item: T) => number | null | undefined, name: (item: T) => string) {
  return (a: T, b: T): number => {
    const x = get(a);
    const y = get(b);
    const xu = x === null || x === undefined;
    const yu = y === null || y === undefined;
    if (xu && yu) return name(a).localeCompare(name(b));
    if (xu) return 1;
    if (yu) return -1;
    if (y !== x) return (y as number) - (x as number);
    return name(a).localeCompare(name(b));
  };
}

/** "Sandeep Chandrasekharan Nair Roja" → "SR". */
export function initials(name: string): string {
  const words = name.trim().split(/\s+/).filter(Boolean);
  if (words.length === 0) return '?';
  const first = words[0][0] ?? '';
  const last = words.length > 1 ? words[words.length - 1][0] ?? '' : '';
  return (first + last).toUpperCase();
}

/** Adds "*" to a figure a stats admin corrected (see PlayerStats.corrected). */
export function correctedMark(text: string, corrected: boolean): string {
  return corrected && text !== '—' ? text + '*' : text;
}
