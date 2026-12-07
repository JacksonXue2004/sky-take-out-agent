import request from '../request';
import { newIdempotencyKey } from '../idempotency';

// One answer can take several LLM calls, and a sleeping free-tier server first has to wake up,
// so this request may take far longer than the default 10 seconds.
const ASSISTANT_TIMEOUT_MS = 90000;

export const sendAssistantMessage = (conversationId: string, message: string) => {
  return request.post('/user/assistant/chat', { conversationId, message }, { timeout: ASSISTANT_TIMEOUT_MS });
};

// Any random id works; this one also works over plain HTTP (see idempotency.ts).
export const newConversationId = () => newIdempotencyKey();
