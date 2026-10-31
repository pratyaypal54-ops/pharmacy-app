/**
 * PHARMCARE V2.0 - AI ASSISTANT & CLINICAL COPILOT CLIENT CONTROLLER
 * Supports Natural Language DB Queries, Voice Speech-to-Text, and Offline Fast Fallback.
 */

(function () {
    'use strict';

    // State
    let chatOpen = false;
    let isRecognizing = false;
    let recognition = null;
    const conversationHistory = [];

    // Context role: default to "CUSTOMER" if not specified
    const contextRole = window.PHARMCARE_AI_ROLE || 'CUSTOMER';

    // DOM Elements creation
    function initAiWidget() {
        if (document.getElementById('pharmcareAiWidget')) return;

        const widgetContainer = document.createElement('div');
        widgetContainer.id = 'pharmcareAiWidget';

        const isCustomer = (contextRole === 'CUSTOMER');
        const launcherText = isCustomer ? 'Ask Health & Store AI' : 'PharmCare AI Copilot';
        const titleText = isCustomer ? 'PharmCare Health & Store Guide' : 'PharmCare Pro AI Copilot';
        const placeholderText = isCustomer
            ? 'Ask about symptoms, medicines, shop timings...'
            : 'Ask stock level, sales report, shelf rack, guide...';

        widgetContainer.innerHTML = `
            <!-- Launcher Trigger Button -->
            <button type="button" id="aiLauncherBtn" class="ai-launcher-btn" title="Open PharmCare AI Assistant">
                <span class="ai-bot-icon">🤖</span>
                <span>${launcherText}</span>
                <span class="ai-badge-v2">v2.0</span>
            </button>

            <!-- Chat Drawer Window -->
            <div id="aiChatWindow" class="ai-chat-window" style="display: none;">
                <div class="ai-chat-header">
                    <div class="ai-chat-title-group">
                        <div class="ai-chat-avatar">💊</div>
                        <div>
                            <h4 class="ai-chat-title">
                                ${titleText}
                                <span class="v2-pill">v2.0</span>
                            </h4>
                            <div class="ai-chat-status">
                                <span class="pulse-dot"></span>
                                <span id="aiStatusLabel">Online • Medical Ready</span>
                            </div>
                        </div>
                    </div>
                    <div class="ai-chat-actions">
                        <button type="button" class="ai-icon-btn" id="aiClearBtn" title="Clear conversation">🗑️</button>
                        <button type="button" class="ai-icon-btn" id="aiCloseBtn" title="Minimize chat">✕</button>
                    </div>
                </div>

                <div class="ai-chat-body" id="aiChatBody">
                    <!-- Welcome message populated dynamically -->
                </div>

                <div class="ai-chat-footer">
                    <div class="ai-input-wrapper">
                        <input type="text" id="aiChatInput" class="ai-chat-input" placeholder="${placeholderText}" autocomplete="off">
                        <button type="button" id="aiMicBtn" class="ai-mic-btn" title="Speak question (Voice Search)">🎙️</button>
                        <button type="button" id="aiSendBtn" class="ai-send-btn" title="Send message">➔</button>
                    </div>
                    <div style="display: flex; justify-content: space-between; align-items: center; font-size: 0.68rem; color: var(--text-dim); padding: 0 4px;">
                        <span>Powered by Gemini &amp; Local Medical Engine</span>
                        <span>Shift+Enter for new line</span>
                    </div>
                </div>
            </div>
        `;

        document.body.appendChild(widgetContainer);

        // Bind events
        document.getElementById('aiLauncherBtn').addEventListener('click', toggleChat);
        document.getElementById('aiCloseBtn').addEventListener('click', toggleChat);
        document.getElementById('aiClearBtn').addEventListener('click', resetChat);
        document.getElementById('aiSendBtn').addEventListener('click', handleSend);

        const input = document.getElementById('aiChatInput');
        input.addEventListener('keydown', function (e) {
            if (e.key === 'Enter' && !e.shiftKey) {
                e.preventDefault();
                handleSend();
            }
        });

        // Setup Speech-to-Text Recognition
        setupSpeechRecognition();

        // Initial welcome message
        addWelcomeMessage();
    }

    function toggleChat() {
        chatOpen = !chatOpen;
        const windowEl = document.getElementById('aiChatWindow');
        const launcherBtn = document.getElementById('aiLauncherBtn');

        if (chatOpen) {
            windowEl.style.display = 'flex';
            launcherBtn.style.display = 'none';
            setTimeout(() => {
                document.getElementById('aiChatInput').focus();
            }, 100);
            scrollChatToBottom();
        } else {
            windowEl.style.display = 'none';
            launcherBtn.style.display = 'inline-flex';
        }
    }

    function addWelcomeMessage() {
        const isCustomer = (contextRole === 'CUSTOMER');
        let initialText, suggestions;

        if (isCustomer) {
            initialText = `Hello! 👋 Welcome to **PharmCare Health & Store Guide**.\n\nI can assist you with:\n- **Symptom & Medicine Guidance:** Which OTC medicine is recommended for mild headaches, fever, cough, acidity, or allergies.\n- **Live Catalog Availability & Prices:** Check if your medicine is in stock right now.\n- **Store Information:** Opening and closing hours, owner & staff contact numbers, address, and WhatsApp home delivery!`;
            suggestions = [
                'Store Opening Hours',
                'Contact Owner & Staff',
                'Medicine for Fever & Headache',
                'Home Delivery on WhatsApp',
                'Medicine for Acidity / Gas'
            ];
        } else {
            initialText = `Hello! 👋 Welcome to **PharmCare Pro AI Copilot (v2.0)**.\n\nI can help manage your pharmacy and assist staff:\n- **Database Inquiries:** Show low stock items, check where a medicine is placed (shelf/rack), or check batch & expiry.\n- **Financial & Sales Reports:** Today's sales summary, revenue, and inventory valuation.\n- **Beginner Tutorials:** Step-by-step guidance on how to make bills, add stock batches, and download backups.`;
            suggestions = [
                'Low Stock Alerts',
                "Today's Sales Report",
                'Inventory Valuation',
                'Easy Operator Guide',
                'Store Opening Hours'
            ];
        }

        renderMessage('bot', initialText, suggestions, null, 'PharmCare Assistant');
    }

    function resetChat() {
        const body = document.getElementById('aiChatBody');
        body.innerHTML = '';
        addWelcomeMessage();
    }

    function handleSend() {
        const input = document.getElementById('aiChatInput');
        const msg = input.value.trim();
        if (!msg) return;

        input.value = '';
        renderMessage('user', msg);

        // Show typing indicator
        showTypingIndicator();

        // Call backend API
        fetch('/api/ai/chat', {
            method: 'POST',
            headers: {
                'Content-Type': 'application/json'
            },
            body: JSON.stringify({
                message: msg,
                contextRole: contextRole
            })
        })
        .then(res => {
            if (!res.ok) throw new Error('Network error: ' + res.status);
            return res.json();
        })
        .then(data => {
            removeTypingIndicator();
            if (data && data.reply) {
                renderMessage('bot', data.reply, data.suggestions, data.disclaimer, data.modelUsed);
            } else {
                renderMessage('bot', 'Sorry, I could not retrieve an answer at this moment.', null, null, 'System');
            }
        })
        .catch(err => {
            removeTypingIndicator();
            renderMessage('bot', '⚠️ Connection notice: ' + err.message + '. Please ensure your server is running.', null, null, 'Error');
        });
    }

    function sendQuickPrompt(promptText) {
        const input = document.getElementById('aiChatInput');
        input.value = promptText;
        handleSend();
    }

    function renderMessage(sender, text, suggestions, disclaimer, modelUsed) {
        const body = document.getElementById('aiChatBody');
        const msgDiv = document.createElement('div');
        msgDiv.className = `ai-msg ${sender}`;

        let formattedText = formatMarkdown(text);

        let disclaimerHtml = '';
        if (disclaimer) {
            disclaimerHtml = `<div class="ai-disclaimer-box">${formatMarkdown(disclaimer)}</div>`;
        }

        let modelHtml = '';
        if (modelUsed && sender === 'bot') {
            modelHtml = `<div class="ai-model-tag">⚡ ${escapeHtml(modelUsed)}</div>`;
        }

        let suggestionsHtml = '';
        if (suggestions && suggestions.length > 0) {
            suggestionsHtml = '<div class="ai-suggestions-container">';
            suggestions.forEach(s => {
                suggestionsHtml += `<button type="button" class="ai-suggestion-chip" data-query="${escapeHtml(s)}">${escapeHtml(s)}</button>`;
            });
            suggestionsHtml += '</div>';
        }

        msgDiv.innerHTML = `
            <div class="ai-msg-bubble">
                ${formattedText}
                ${disclaimerHtml}
                ${modelHtml}
                ${suggestionsHtml}
            </div>
        `;

        body.appendChild(msgDiv);

        // Bind suggestion chips
        msgDiv.querySelectorAll('.ai-suggestion-chip').forEach(btn => {
            btn.addEventListener('click', function () {
                sendQuickPrompt(this.getAttribute('data-query'));
            });
        });

        scrollChatToBottom();
    }

    function showTypingIndicator() {
        removeTypingIndicator();
        const body = document.getElementById('aiChatBody');
        const typingDiv = document.createElement('div');
        typingDiv.className = 'ai-msg bot';
        typingDiv.id = 'aiTypingIndicator';
        typingDiv.innerHTML = `
            <div class="ai-msg-bubble" style="padding: 8px 12px;">
                <div class="ai-typing-indicator">
                    <span class="ai-typing-dot"></span>
                    <span class="ai-typing-dot"></span>
                    <span class="ai-typing-dot"></span>
                    <span style="font-size: 0.72rem; color: var(--text-muted); margin-left: 6px;">Analyzing medical &amp; store data...</span>
                </div>
            </div>
        `;
        body.appendChild(typingDiv);
        scrollChatToBottom();
    }

    function removeTypingIndicator() {
        const ind = document.getElementById('aiTypingIndicator');
        if (ind) ind.remove();
    }

    function scrollChatToBottom() {
        const body = document.getElementById('aiChatBody');
        if (body) {
            body.scrollTop = body.scrollHeight;
        }
    }

    // Speech-to-Text Recognition Setup
    function setupSpeechRecognition() {
        const micBtn = document.getElementById('aiMicBtn');
        const SpeechRec = window.SpeechRecognition || window.webkitSpeechRecognition;

        if (!SpeechRec) {
            micBtn.style.display = 'none'; // Browser does not support speech recognition
            return;
        }

        recognition = new SpeechRec();
        recognition.continuous = false;
        recognition.interimResults = false;
        recognition.lang = 'en-US';

        recognition.onstart = function () {
            isRecognizing = true;
            micBtn.classList.add('listening');
            micBtn.title = 'Listening... Speak your question now';
        };

        recognition.onresult = function (event) {
            if (event.results && event.results[0] && event.results[0][0]) {
                const transcript = event.results[0][0].transcript;
                const input = document.getElementById('aiChatInput');
                input.value = transcript;
                handleSend();
            }
        };

        recognition.onerror = function () {
            isRecognizing = false;
            micBtn.classList.remove('listening');
            micBtn.title = 'Speak question (Voice Search)';
        };

        recognition.onend = function () {
            isRecognizing = false;
            micBtn.classList.remove('listening');
            micBtn.title = 'Speak question (Voice Search)';
        };

        micBtn.addEventListener('click', function () {
            if (isRecognizing) {
                recognition.stop();
            } else {
                try {
                    recognition.start();
                } catch (e) {
                    console.error('Speech recognition error:', e);
                }
            }
        });
    }

    // Lightweight Safe Markdown Parser for Assistant Responses
    function formatMarkdown(text) {
        if (!text) return '';

        // Process markdown tables
        let parsed = text;

        // Code blocks: `code`
        parsed = parsed.replace(/`([^`]+)`/g, '<code style="background: rgba(0, 229, 255, 0.1); color: var(--neon-cyan); padding: 2px 6px; border-radius: 4px; font-family: monospace; font-size: 0.82em;">$1</code>');

        // Headers
        parsed = parsed.replace(/^### (.*$)/gim, '<h5 style="color: var(--neon-cyan); margin: 6px 0 4px 0; font-size: 0.92rem;">$1</h5>');
        parsed = parsed.replace(/^## (.*$)/gim, '<h4 style="color: var(--neon-green); margin: 8px 0 4px 0; font-size: 0.98rem;">$1</h4>');

        // Bold & Italic
        parsed = parsed.replace(/\*\*(.*?)\*\*/g, '<strong>$1</strong>');
        parsed = parsed.replace(/\*(.*?)\*/g, '<em>$1</em>');

        // Markdown links: [text](url)
        parsed = parsed.replace(/\[([^\]]+)\]\(([^)]+)\)/g, '<a href="$2" target="_blank" rel="noopener">$1</a>');

        // Blockquotes: > quote
        parsed = parsed.replace(/^> (.*$)/gim, '<div style="border-left: 3px solid var(--neon-cyan); padding-left: 8px; margin: 6px 0; color: var(--text-main);">$1</div>');

        // Bullet lists
        parsed = parsed.replace(/^\s*-\s+(.*$)/gim, '<li style="margin-left: 16px; margin-bottom: 3px;">$1</li>');

        // Simple table converter for lines with |
        parsed = convertMarkdownTables(parsed);

        // Line breaks
        parsed = parsed.replace(/\n\n/g, '<p></p>');
        parsed = parsed.replace(/\n/g, '<br>');

        return parsed;
    }

    function convertMarkdownTables(str) {
        const lines = str.split('\n');
        let inTable = false;
        let tableHtml = '';
        let resultLines = [];

        for (let i = 0; i < lines.length; i++) {
            const line = lines[i].trim();
            if (line.startsWith('|') && line.endsWith('|')) {
                // Table separator line |---|---|
                if (line.includes('---')) {
                    continue;
                }
                if (!inTable) {
                    inTable = true;
                    tableHtml = '<table><thead>';
                    const headers = line.split('|').filter(c => c.trim().length > 0);
                    tableHtml += '<tr>' + headers.map(h => '<th>' + h.trim() + '</th>').join('') + '</tr></thead><tbody>';
                } else {
                    const cells = line.split('|').filter(c => c.trim().length > 0);
                    tableHtml += '<tr>' + cells.map(c => '<td>' + c.trim() + '</td>').join('') + '</tr>';
                }
            } else {
                if (inTable) {
                    inTable = false;
                    tableHtml += '</tbody></table>';
                    resultLines.push(tableHtml);
                    tableHtml = '';
                }
                resultLines.push(line);
            }
        }
        if (inTable) {
            tableHtml += '</tbody></table>';
            resultLines.push(tableHtml);
        }

        return resultLines.join('\n');
    }

    function escapeHtml(str) {
        if (!str) return '';
        return str.replace(/&/g, '&amp;')
                  .replace(/</g, '&lt;')
                  .replace(/>/g, '&gt;')
                  .replace(/"/g, '&quot;')
                  .replace(/'/g, '&#039;');
    }

    // Auto-initialize when DOM is ready
    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', initAiWidget);
    } else {
        initAiWidget();
    }
})();
