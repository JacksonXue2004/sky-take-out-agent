import request from '../request';
import { newIdempotencyKey } from '../idempotency';

// One answer can take several LLM calls, and a sleeping free-tier server first has to wake up.
// The request layer's timeout (API_CONFIG.timeout in config.ts) already allows for both.
export const sendAssistantMessage = (conversationId: string, message: string) => {
  return request.post('/user/assistant/chat', { conversationId, message });
};

// Any random id works; this one also works over plain HTTP (see idempotency.ts).
export const newConversationId = () => newIdempotencyKey();
