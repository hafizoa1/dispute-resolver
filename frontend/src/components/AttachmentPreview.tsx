import { api } from '../api/client';
import type { EvidencePreviewItem } from '../api/types';
import { isTextFile } from '../lib/format';

interface AttachmentPreviewProps {
  disputeId: string;
  item: EvidencePreviewItem;
  // Known for live evidence; snapshots don't carry it, so the file name decides.
  contentType?: string | null;
}

export function AttachmentPreview({ disputeId, item, contentType }: AttachmentPreviewProps) {
  const { fileName, observationText, showsServiceDelivered } = item;
  return (
    <li className="card">
      <p><strong>{fileName}</strong></p>
      <p>“{observationText ?? 'No observation recorded'}”</p>
      {showsServiceDelivered === true && (
        <p className="hint">Merchant declares this shows the service was provided (not checked).</p>
      )}
      <AttachmentContent disputeId={disputeId} item={item} contentType={contentType} />
    </li>
  );
}

function AttachmentContent({ disputeId, item, contentType }: AttachmentPreviewProps) {
  const { evidenceId, fileName, attachmentContent } = item;

  if (isTextFile(fileName, contentType)) {
    return <pre className="draft">{attachmentContent}</pre>;
  }
  return (
    <p className="hint">
      Not a text file, so it isn't shown here.{' '}
      <a href={api.evidenceFileUrl(disputeId, evidenceId)} target="_blank" rel="noreferrer">
        Open the attachment
      </a>
    </p>
  );
}
