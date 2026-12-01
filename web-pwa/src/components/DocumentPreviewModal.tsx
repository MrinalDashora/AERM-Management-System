import React, { useEffect, useState } from 'react';
import { Download, ExternalLink, FileText, X } from 'lucide-react';
import { triggerBrowserDownload } from '../lib/repository';
import { formatFileSize, type DownloadedDocument } from '../types/aerm';

interface DocumentPreviewModalProps {
  document: DownloadedDocument | null;
  onClose: () => void;
}

export const DocumentPreviewModal: React.FC<DocumentPreviewModalProps> = ({ document: docObj, onClose }) => {
  const [textContent, setTextContent] = useState<string | null>(null);

  useEffect(() => {
    if (!docObj) {
      setTextContent(null);
      return;
    }
    const isText =
      docObj.mimeType.startsWith('text/') ||
      /\.(txt|md|csv|json|log)$/i.test(docObj.fileName);
    if (!isText) {
      setTextContent(null);
      return;
    }
    let active = true;
    docObj.blob
      .text()
      .then((t) => {
        if (active) setTextContent(t.slice(0, 200_000));
      })
      .catch(() => {
        if (active) setTextContent(null);
      });
    return () => {
      active = false;
    };
  }, [docObj]);

  if (!docObj) return null;

  const isImage =
    docObj.mimeType.startsWith('image/') ||
    /\.(png|jpe?g|gif|webp|bmp|svg)$/i.test(docObj.fileName);
  const isPdf =
    docObj.mimeType === 'application/pdf' || /\.pdf$/i.test(docObj.fileName);

  return (
    <div
      className="fixed inset-0 z-50 bg-black/70 backdrop-blur-sm flex items-center justify-center p-3 sm:p-5"
      onClick={onClose}
    >
      <div
        className="aerm-card max-w-3xl w-full max-h-[90vh] flex flex-col overflow-hidden shadow-2xl"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="p-4 border-b border-[var(--border)] flex items-center justify-between gap-3">
          <div className="flex items-center gap-2.5 min-w-0">
            <div className="w-9 h-9 rounded-xl bg-[var(--primary-soft)] text-[var(--primary)] flex items-center justify-center shrink-0">
              <FileText className="w-4 h-4" />
            </div>
            <div className="min-w-0">
              <div className="text-sm font-bold truncate">{docObj.fileName}</div>
              <div className="text-[11px] text-[var(--ink-secondary)]">
                {docObj.mimeType || 'Document'}
                {docObj.sizeBytes > 0 ? ` • ${formatFileSize(docObj.sizeBytes)}` : ''}
              </div>
            </div>
          </div>
          <div className="flex items-center gap-2 shrink-0">
            <button
              type="button"
              onClick={() => triggerBrowserDownload(docObj)}
              className="aerm-btn-primary !min-h-[36px] !px-3 text-xs"
            >
              <Download className="w-4 h-4" />
              Download
            </button>
            <a
              href={docObj.blobUrl}
              target="_blank"
              rel="noopener noreferrer"
              className="aerm-btn-secondary !min-h-[36px] !px-2.5 text-xs"
              aria-label="Open in new tab"
            >
              <ExternalLink className="w-4 h-4" />
            </a>
            <button
              type="button"
              onClick={onClose}
              aria-label="Close preview"
              className="p-2 rounded-xl text-[var(--ink-secondary)] hover:text-[var(--ink)] hover:bg-[var(--bg-subtle)]"
            >
              <X className="w-5 h-5" />
            </button>
          </div>
        </div>

        <div className="flex-1 overflow-auto bg-[var(--bg-subtle)]/50 p-4 flex items-center justify-center min-h-[280px]">
          {isImage ? (
            <img
              src={docObj.blobUrl}
              alt={docObj.fileName}
              className="max-w-full max-h-[68vh] rounded-xl object-contain shadow"
            />
          ) : isPdf ? (
            <iframe
              src={docObj.blobUrl}
              title={docObj.fileName}
              className="w-full h-[68vh] rounded-xl border border-[var(--border)] bg-white"
            />
          ) : textContent !== null ? (
            <pre className="w-full max-h-[68vh] overflow-auto text-xs font-mono-aerm bg-[var(--bg-surface)] border border-[var(--border)] rounded-xl p-4 whitespace-pre-wrap">
              {textContent}
            </pre>
          ) : (
            <div className="text-center space-y-3 py-8 px-4">
              <div className="w-14 h-14 mx-auto rounded-2xl bg-[var(--primary-soft)] text-[var(--primary)] flex items-center justify-center">
                <FileText className="w-7 h-7" />
              </div>
              <div className="space-y-1">
                <div className="text-sm font-bold">{docObj.fileName}</div>
                <p className="text-xs text-[var(--ink-secondary)]">
                  Inline preview is not supported for this file type. Tap Download below to save and open it.
                </p>
              </div>
              <button
                type="button"
                onClick={() => triggerBrowserDownload(docObj)}
                className="aerm-btn-primary text-xs"
              >
                <Download className="w-4 h-4" />
                Download {docObj.fileName}
              </button>
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
