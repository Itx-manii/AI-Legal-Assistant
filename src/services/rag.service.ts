import authHeader from './auth-header';

const API_URL = '/api/rag';

/**
 * Frontend service for RAG document management:
 * - Upload documents for ingestion into the vector store
 * - List all ingested documents
 * - Delete a document by filename
 */
const RagService = {

  /**
   * Upload a file (PDF, DOCX, TXT) to the RAG ingestion pipeline.
   * Returns { message, filename, chunks } on success.
   */
  async uploadDocument(file: File, onProgress?: (pct: number) => void): Promise<{ message: string; filename: string; chunks: number }> {
    return new Promise((resolve, reject) => {
      const formData = new FormData();
      formData.append('file', file);

      const xhr = new XMLHttpRequest();
      xhr.open('POST', `${API_URL}/upload`);

      // Attach JWT header
      const headers = authHeader();
      Object.entries(headers).forEach(([key, val]) => {
        xhr.setRequestHeader(key, val as string);
      });

      if (onProgress) {
        xhr.upload.addEventListener('progress', (e) => {
          if (e.lengthComputable) {
            onProgress(Math.round((e.loaded / e.total) * 100));
          }
        });
      }

      xhr.onload = () => {
        if (xhr.status >= 200 && xhr.status < 300) {
          resolve(JSON.parse(xhr.responseText));
        } else {
          let msg = `Upload failed (${xhr.status})`;
          try { msg = JSON.parse(xhr.responseText)?.error || msg; } catch {}
          reject(new Error(msg));
        }
      };

      xhr.onerror = () => reject(new Error('Network error during upload'));
      xhr.send(formData);
    });
  },

  /**
   * Fetch real-time AI embedding processing progress (0-100)
   */
  async getIngestionProgress(filename: string): Promise<number> {
    try {
      const res = await fetch(`${API_URL}/progress?filename=${encodeURIComponent(filename)}`, {
        headers: authHeader()
      });
      if (res.ok) {
        const data = await res.json();
        return data.progress || 0;
      }
    } catch (e) {
      // Ignore network errors on polling
    }
    return 0;
  },

  /**
   * Returns a list of all ingested document filenames.
   */
  async listDocuments(): Promise<string[]> {
    const res = await fetch(`${API_URL}/documents`, {
      headers: { ...authHeader(), 'Content-Type': 'application/json' }
    });
    if (!res.ok) throw new Error(`Failed to list documents (${res.status})`);
    return res.json();
  },

  /**
   * Deletes a document and all its vector chunks by filename.
   */
  async deleteDocument(filename: string): Promise<void> {
    const res = await fetch(`${API_URL}/documents/${encodeURIComponent(filename)}`, {
      method: 'DELETE',
      headers: authHeader()
    });
    if (!res.ok) throw new Error(`Failed to delete document (${res.status})`);
  }
};

export default RagService;
