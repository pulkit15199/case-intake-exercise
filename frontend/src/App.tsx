import { useState, useEffect, useCallback } from 'react';
import { fetchCatalog, fetchDocuments, fetchDocument } from './api/client';
import type { Highlight } from './utils/highlights';
import { useApi } from './hooks/useApi';
import { TopBar } from './components/TopBar';
import { DocumentPane } from './components/DocumentPane';
import { FieldsPane } from './components/FieldsPane';
import { ErrorState } from './components/ErrorState';
import { SkeletonBlock } from './components/Skeleton';
import styles from './App.module.css';

export default function App() {
  const { state: catalogState, retry: retryCatalog } = useApi('catalog', fetchCatalog);
  const { state: docsState, retry: retryDocs } = useApi('docs', fetchDocuments);

  const [selectedDocId, setSelectedDocId]     = useState<string | null>(null);
  const [selectedFieldId, setSelectedFieldId] = useState<string | null>(null);
  const [highlights, setHighlights]           = useState<Highlight[]>([]);
  const [animKey, setAnimKey]                 = useState(0);

  // Auto-select first document when list loads
  useEffect(() => {
    if (docsState.status === 'success' && docsState.data.length > 0 && !selectedDocId) {
      setSelectedDocId(docsState.data[0].id);
    }
  }, [docsState, selectedDocId]);

  const docFetcher = useCallback(
    () => fetchDocument(selectedDocId ?? ''),
    [selectedDocId],
  );
  const { state: docState, retry: retryDoc } = useApi(
    selectedDocId ? `doc:${selectedDocId}` : null,
    docFetcher,
  );

  const handleHighlightsChange = useCallback((hl: Highlight[], key: number) => {
    setHighlights(hl);
    setAnimKey(key);
  }, []);

  /** Shared field-selection handler: called by both FieldsPane and DocumentPane. */
  const handleSelectField = useCallback((fieldId: string) => {
    // Empty string is used as a "clear" signal when switching cases
    setSelectedFieldId(fieldId || null);
  }, []);

  const handleSelectDoc = useCallback((id: string) => {
    setSelectedDocId(id);
    setSelectedFieldId(null);
    setHighlights([]);
  }, []);

  // ── Loading skeleton ───────────────────────────────────────────────────────
  if (catalogState.status === 'loading' || docsState.status === 'loading') {
    return (
      <div className={styles.fullPage}>
        <div className={styles.loadingLayout}>
          <SkeletonBlock lines={6} />
        </div>
      </div>
    );
  }

  // ── Catalog error ──────────────────────────────────────────────────────────
  if (catalogState.status === 'error') {
    return (
      <div className={styles.fullPage}>
        <ErrorState label="catalog" message={catalogState.error} onRetry={retryCatalog} />
      </div>
    );
  }

  // ── Documents error ────────────────────────────────────────────────────────
  if (docsState.status === 'error') {
    return (
      <div className={styles.fullPage}>
        <ErrorState label="document list" message={docsState.error} onRetry={retryDocs} />
      </div>
    );
  }

  const catalog = catalogState.status === 'success' ? catalogState.data : null;
  const documents = docsState.status === 'success' ? docsState.data : [];

  // ── Empty document list ────────────────────────────────────────────────────
  if (documents.length === 0) {
    return (
      <div className={styles.fullPage}>
        <div className={styles.emptyState}>
          <h2>No documents found</h2>
          <p>Add <code>.txt</code> files to the documents directory to get started.</p>
        </div>
      </div>
    );
  }

  if (!catalog || !selectedDocId) return null;

  // Field ids in catalog definition order — derived from catalog data, not literals
  const fieldOrder = catalog.fields.map(f => f.id);

  const docTitle = documents.find(d => d.id === selectedDocId)?.title ?? selectedDocId;
  const docText  = docState.status === 'success' ? docState.data.text : '';
  const extraction = docState.status === 'success' ? (docState.data.extraction ?? null) : null;

  return (
    <div className={styles.app}>
      <TopBar
        documents={documents}
        selectedId={selectedDocId}
        onSelect={handleSelectDoc}
      />

      <main className={styles.main}>
        {/* Left pane — document text */}
        {docState.status === 'loading' ? (
          <div style={{ padding: 'var(--space-6)' }}>
            <SkeletonBlock lines={12} gap="12px" />
          </div>
        ) : docState.status === 'error' ? (
          <ErrorState
            label={`document ${selectedDocId}`}
            message={docState.error}
            onRetry={retryDoc}
          />
        ) : (
          <DocumentPane
            docId={selectedDocId}
            title={docTitle}
            text={docText}
            highlights={highlights}
            animationKey={animKey}
            onFieldSelect={handleSelectField}
            fieldOrder={fieldOrder}
            selectedFieldId={selectedFieldId}
          />
        )}

        {/* Right pane — fields */}
        {docState.status === 'loading' ? (
          <div style={{ padding: 'var(--space-6)', borderLeft: '1px solid var(--color-border)' }}>
            <SkeletonBlock lines={10} gap="14px" />
          </div>
        ) : docState.status === 'error' ? null : (
          <FieldsPane
            catalog={catalog}
            extraction={extraction}
            selectedFieldId={selectedFieldId}
            onSelectField={handleSelectField}
            onHighlightsChange={handleHighlightsChange}
          />
        )}
      </main>
    </div>
  );
}
