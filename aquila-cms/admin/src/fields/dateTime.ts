// Conversions between the ISO instant the server stores and the local date and time the user edits.

/** A date and time in the browser's time zone. `month` counts from 1, unlike a Date's. */
export interface LocalParts {
  year: number
  month: number
  day: number
  hour: number
  minute: number
}

/** The local date and time of an ISO instant, or null when the string is not a date. */
export function toLocalParts(iso: string): LocalParts | null {
  const d = new Date(iso)
  if (Number.isNaN(d.getTime())) return null
  return { year: d.getFullYear(), month: d.getMonth() + 1, day: d.getDate(), hour: d.getHours(), minute: d.getMinutes() }
}

/** Local wall-clock parts to an ISO-8601 string with an offset (always "Z"). */
export function fromLocalParts(year: number, month: number, day: number, hour: number, minute: number): string {
  return new Date(year, month - 1, day, hour, minute).toISOString()
}
