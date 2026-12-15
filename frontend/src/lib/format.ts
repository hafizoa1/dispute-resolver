// Minor units (kobo, pence) shown as money AND as the raw stored number, so a units bug
// is visible on screen instead of hidden by formatting. Assumes 2 decimal places, which
// holds for NGN and GBP.
export function money(minor: number, currency: string): string {
  const formatted = new Intl.NumberFormat('en-NG', { style: 'currency', currency }).format(minor / 100);
  return `${formatted} (${minor})`;
}

export function dateTime(iso: string | null): string {
  if (!iso) {
    return 'not recorded';
  }
  return new Date(iso).toLocaleString();
}

// Only text attachments are shown inline. The backend decodes every attachment as UTF-8
// text for the preview, so a PDF or image would render as garbage - those are linked
// instead. contentType is only known for live evidence; snapshots fall back to the name.
export function isTextFile(fileName: string, contentType?: string | null): boolean {
  if (contentType) return contentType.startsWith('text/');
  return /\.(txt|md|csv|json|log)$/i.test(fileName);
}
