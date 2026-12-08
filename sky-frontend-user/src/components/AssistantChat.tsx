import { FormEvent, useEffect, useRef, useState } from 'react';
import { useAuthStore } from '@/store/auth';
import { useCartStore } from '@/store/cart';
import { newConversationId, sendAssistantMessage } from '@/lib/api/assistant';
import { AssistantReply } from '@/types';

interface ChatMessage {
  from: 'customer' | 'assistant';
  text: string;
  notice?: boolean;
}

// Kept for the browser tab, so the chat survives a page reload but not a new session.
const CONVERSATION_KEY = 'sky-assistant-conversation';
const MESSAGES_KEY = 'sky-assistant-messages';

const SUGGESTIONS = [
  'Something spicy for two, under $40',
  'What is in my cart?',
  'Where is my last order?',
];

const savedMessages = (): ChatMessage[] => {
  try {
    return JSON.parse(sessionStorage.getItem(MESSAGES_KEY) || '[]');
  } catch {
    return [];
  }
};

export default function AssistantChat() {
  const authenticated = useAuthStore((state) => state.isAuthenticated);
  const fetchCart = useCartStore((state) => state.fetchCart);
  const [open, setOpen] = useState(false);
  const [messages, setMessages] = useState<ChatMessage[]>(savedMessages);
  const [draft, setDraft] = useState('');
  const [waiting, setWaiting] = useState(false);
  const [slow, setSlow] = useState(false);
  const bottom = useRef<HTMLDivElement>(null);

  useEffect(() => {
    sessionStorage.setItem(MESSAGES_KEY, JSON.stringify(messages));
  }, [messages]);

  useEffect(() => {
    bottom.current?.scrollIntoView({ behavior: 'smooth' });
  }, [messages, waiting, open]);

  // Signing out ends the conversation, so the next person on this browser does not see it.
  useEffect(() => {
    if (!authenticated) {
      sessionStorage.removeItem(CONVERSATION_KEY);
      setMessages([]);
      setOpen(false);
    }
  }, [authenticated]);

  if (!authenticated) return null;

  const startOver = () => {
    sessionStorage.removeItem(CONVERSATION_KEY);
    setMessages([]);
  };

  const send = async (text: string) => {
    const message = text.trim();
    if (!message || waiting) return;
    let conversationId = sessionStorage.getItem(CONVERSATION_KEY);
    if (!conversationId) {
      conversationId = newConversationId();
      sessionStorage.setItem(CONVERSATION_KEY, conversationId);
    }
    setMessages((current) => [...current, { from: 'customer', text: message }]);
    setDraft('');
    setWaiting(true);
    const slowTimer = window.setTimeout(() => setSlow(true), 8000);
    try {
      const response = await sendAssistantMessage(conversationId, message);
      const answer: AssistantReply = response.data;
      setMessages((current) => [...current, { from: 'assistant', text: answer.reply, notice: answer.degraded }]);
      if (answer.cartChanged) void fetchCart();
    } catch {
      setMessages((current) => [...current, {
        from: 'assistant', text: 'Sorry, your message did not get through. Please try again.', notice: true,
      }]);
    } finally {
      window.clearTimeout(slowTimer);
      setSlow(false);
      setWaiting(false);
    }
  };

  const submit = (event: FormEvent) => {
    event.preventDefault();
    void send(draft);
  };

  return (
    <>
      {open && (
        <section
          aria-label="Ordering assistant"
          className="fixed bottom-24 right-4 sm:right-6 z-50 w-[22rem] max-w-[calc(100vw-2rem)] h-[32rem] max-h-[70vh] bg-white rounded-2xl shadow-2xl border border-gray-100 flex flex-col"
        >
          <header className="flex items-center justify-between px-4 py-3 border-b border-gray-100">
            <div>
              <h2 className="font-semibold text-gray-900">Ordering assistant</h2>
              <p className="text-xs text-gray-500">It can fill your cart. You always check out yourself. Please don't share personal details.</p>
            </div>
            <div className="flex items-center gap-2 text-sm">
              <button type="button" onClick={startOver} className="whitespace-nowrap text-gray-500 hover:text-orange-500">New chat</button>
              <button type="button" onClick={() => setOpen(false)} aria-label="Close the assistant" className="text-gray-400 hover:text-gray-700 text-lg leading-none">×</button>
            </div>
          </header>

          <div className="flex-1 overflow-y-auto px-4 py-3 space-y-3">
            {messages.length === 0 && (
              <div className="space-y-2">
                <p className="text-sm text-gray-600">Tell me what you feel like eating, and I can put it in your cart.</p>
                {SUGGESTIONS.map((suggestion) => (
                  <button
                    key={suggestion}
                    type="button"
                    onClick={() => void send(suggestion)}
                    className="block w-full text-left text-sm bg-orange-50 text-orange-700 rounded-lg px-3 py-2 hover:bg-orange-100"
                  >
                    {suggestion}
                  </button>
                ))}
              </div>
            )}
            {messages.map((message, index) => (
              <div key={index} className={message.from === 'customer' ? 'flex justify-end' : 'flex justify-start'}>
                <p
                  className={`max-w-[85%] whitespace-pre-wrap rounded-2xl px-3 py-2 text-sm ${
                    message.from === 'customer'
                      ? 'bg-orange-500 text-white'
                      : message.notice
                        ? 'bg-amber-50 text-amber-800 border border-amber-200'
                        : 'bg-gray-100 text-gray-800'
                  }`}
                >
                  {message.text}
                </p>
              </div>
            ))}
            {waiting && (
              <p className="text-sm text-gray-500">
                {slow ? 'Waking up the assistant, this can take up to a minute…' : 'Thinking…'}
              </p>
            )}
            <div ref={bottom} />
          </div>

          <form onSubmit={submit} className="flex gap-2 p-3 border-t border-gray-100">
            <input
              value={draft}
              onChange={(event) => setDraft(event.target.value)}
              maxLength={500}
              placeholder="Ask about the menu or your order"
              aria-label="Message to the assistant"
              className="flex-1 rounded-lg border border-gray-200 px-3 py-2 text-sm focus:outline-none focus:border-orange-400"
            />
            <button
              type="submit"
              disabled={waiting || !draft.trim()}
              className="bg-orange-500 text-white rounded-lg px-4 py-2 text-sm hover:bg-orange-600 disabled:opacity-50"
            >
              Send
            </button>
          </form>
        </section>
      )}

      <button
        type="button"
        onClick={() => setOpen((current) => !current)}
        aria-expanded={open}
        className="fixed bottom-6 right-4 sm:right-6 z-50 bg-orange-500 text-white rounded-full shadow-lg px-5 py-3 font-medium hover:bg-orange-600"
      >
        {open ? 'Close' : 'Ask AI'}
      </button>
    </>
  );
}
