/** Next index in a list of `length` items, wrapping around (↑ ↓ in search results). */
export function moveIndex(current: number, delta: number, length: number): number {
  if (length === 0) return 0;
  return (((current + delta) % length) + length) % length;
}
