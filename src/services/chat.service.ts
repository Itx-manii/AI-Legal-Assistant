import authHeader from './auth-header';

const API_URL = '/api/chat';

class ChatService {
    async saveChatSession(title: string, mode: string, messages: any[], id?: number) {
        if (!messages || messages.length === 0) return null; // Nothing to save

        try {
            const token = authHeader();
            if (!token.Authorization) {
                return null;
            }

            const payload = {
                id: id || null,
                title: title || 'New Chat',
                mode: mode,
                messages: messages.map(m => ({
                    content: typeof m.text === 'string' ? m.text : (m.content || ''),
                    role: m.role || 'user',
                    mode: m.mode || 'simple', // Ensure mode is preserved during save
                    ragUsed: m.ragUsed || false,
                    timestamp: m.timestamp instanceof Date ? m.timestamp.toISOString() : (m.timestamp || new Date().toISOString())
                }))
            };

            const response = await fetch(API_URL + '/save', {
                method: 'POST',
                headers: {
                    ...token,
                    'Content-Type': 'application/json'
                },
                body: JSON.stringify(payload)
            });

            if (response.ok) {
                const data = await response.json();
                return data.id; // Extract the session ID from the object
            } else if (response.status === 401) {
                // Token expired or invalid — skip save silently
                return null;
            } else {
                const errorData = await response.text();
                throw new Error(errorData || `Server returned ${response.status}`);
            }
        } catch (error: any) {
            throw error;
        }
    }

    async getChatHistory() {
        try {
            const response = await fetch(API_URL + '/history', {
                headers: authHeader()
            });
            if (response.ok) {
                return await response.json();
            } else if (response.status === 401) {
                throw new Error('Unauthorized');
            }
        } catch (error: any) {
            console.error('[ChatService] Error fetching history:', error?.message || error);
            const detailedError: any = new Error(error?.message || 'Failed to fetch history');
            detailedError.status = error?.status;
            throw detailedError;
        }
        return [];
    }

    async getChatSession(id: number) {
        try {
            const response = await fetch(API_URL + '/session/' + id, {
                headers: authHeader()
            });
            if (response.ok) {
                return await response.json();
            } else if (response.status === 401) {
                throw new Error('Unauthorized');
            }
        } catch (error: any) {
            console.error(`[ChatService] Error fetching session ${id}:`, error?.message || error);
            const detailedError: any = new Error(error?.message || `Failed to fetch session ${id}`);
            detailedError.status = error?.status || 500;
            throw detailedError;
        }
        return null;
    }

    async deleteChatSession(id: number) {
        try {
            const response = await fetch(API_URL + '/session/' + id, {
                method: 'DELETE',
                headers: authHeader()
            });
            return response.ok;
        } catch (error) {
            return false;
        }
    }

    async uploadChatFile(file: File, sessionId: number, signal?: AbortSignal) {
        const formData = new FormData();
        formData.append('file', file);
        formData.append('sessionId', sessionId.toString());

        const response = await fetch(API_URL + '/upload', {
            method: 'POST',
            headers: {
                ...authHeader()
            },
            body: formData,
            signal
        });

        if (!response.ok) {
            const errorText = await response.text();
            throw new Error(errorText || 'Upload failed');
        }

        return await response.json();
    }

    async generateAIResponse(
        prompt: string, 
        mode: string, 
        sessionId: number | null | undefined,
        onChunk: (chunk: string) => void,
        onMetadata: (metadata: any) => void,
        onStatus: (status: string) => void,
        signal?: AbortSignal
    ): Promise<void> {
        try {
            const payload: any = { prompt, mode };
            if (sessionId) payload.sessionId = sessionId.toString();

            const response = await fetch(API_URL + '/stream', {
                method: 'POST',
                headers: {
                    ...authHeader(),
                    'Content-Type': 'application/json'
                },
                body: JSON.stringify(payload),
                signal
            });

            if (!response.ok) {
                const errorData = await response.text();
                throw new Error(errorData || 'Failed to generate AI response');
            }

            const reader = response.body?.getReader();
            if (!reader) throw new Error('Response body is not readable');

            const decoder = new TextDecoder();
            let accumulated = '';

            while (true) {
                const { done, value } = await reader.read();
                if (done) break;

                accumulated += decoder.decode(value, { stream: true });
                
                const lines = accumulated.split('\n');
                accumulated = lines.pop() || ''; // Keep the last partial line

                for (let line of lines) {
                    const trimmedLine = line.trim();
                    if (!trimmedLine.startsWith('data:')) continue;
                    
                    // The content is everything after 'data:'
                    // If the AI sends a newline, the chunk is often just 'data:' followed by '\n' in the protocol
                    // In our split, it might show up as 'data: ' or just 'data:'
                    let content = line.substring(5);

                    // SPECIAL HANDLE FOR NEWLINES: 
                    // If content is empty or is a carriage return, treat it as a newline.
                    // DO NOT replace standalone spaces (' ') with newlines, as this breaks sentence formatting.
                    if (content === '' || content === '\r') {
                        content = '\n';
                    }

                    if (content.trim() === '[DONE]') return;

                    if (content.startsWith('[STATUS]')) {
                        onStatus(content.substring(8));
                    } else if (content.startsWith('[METADATA]')) {
                        try {
                            const metadata = JSON.parse(content.substring(10));
                            onMetadata(metadata);
                        } catch (e) {
                            console.error('Failed to parse metadata:', e);
                        }
                    } else if (content.startsWith('[ERROR]')) {
                        throw new Error(content.substring(7));
                    } else {
                        // Pass the chunk (word, space, or newline) to the typewriter
                        onChunk(content);
                    }
                }
            }
        } catch (error: any) {
            if (error.name === 'AbortError') throw error;
            console.error('[ChatService] Error generating response:', error);
            throw error;
        }
    }

    async downloadChatPdf(id: number) {
        try {
            const response = await fetch(`${API_URL}/session/${id}/download`, {
                headers: authHeader()
            });
            if (response.ok) {
                return await response.blob();
            } else if (response.status === 401) {
                throw new Error('Unauthorized');
            }
        } catch (error: any) {
            console.error(`[ChatService] Error downloading PDF for session ${id}:`, error?.message || error);
            throw error;
        }
        return null;
    }
}

export default new ChatService();
