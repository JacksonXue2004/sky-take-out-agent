import axios from 'axios';
import { API_BASE_URL, API_CONFIG, TOKEN_HEADER, getToken, removeToken } from './config';
import toast from 'react-hot-toast';

export const AUTH_EXPIRED_EVENT = 'sky:auth-expired';

// While the free API host wakes up, requests can take over a minute. A request that has waited longer than
// wakeNoticeAfterMs opens one notice explaining the delay, but only if the server has been silent for as long
// as the host takes to fall asleep; the notice closes when the last slow request settles. A request that is
// slow while the server is awake, such as an assistant answer, opens none.
const WAKE_NOTICE_ID = 'server-waking';
const WAKE_NOTICE = 'Waking up the demo server. Free hosting sleeps when idle, so the first load can take about a minute.';
const waiting = new WeakMap<object, { timer: number; slow: boolean }>();
let slowRequests = 0;
let lastAnsweredAt = 0;

function watch(config: object) {
  const entry = { timer: 0, slow: false };
  entry.timer = window.setTimeout(() => {
    if (Date.now() - lastAnsweredAt < API_CONFIG.sleepsAfterIdleMs) return;
    entry.slow = true;
    slowRequests += 1;
    toast.loading(WAKE_NOTICE, { id: WAKE_NOTICE_ID });
  }, API_CONFIG.wakeNoticeAfterMs);
  waiting.set(config, entry);
}

// answered: the server itself sent a response, so it is awake. A timeout, a network error or a 5xx (which
// the proxies in front of a waking server can return) does not show that.
function settle(config: object | undefined, answered: boolean) {
  if (answered) lastAnsweredAt = Date.now();
  if (!config) return;
  const entry = waiting.get(config);
  if (!entry) return;
  waiting.delete(config);
  window.clearTimeout(entry.timer);
  if (entry.slow) {
    slowRequests -= 1;
    if (slowRequests === 0) toast.dismiss(WAKE_NOTICE_ID);
  }
}

const request = axios.create({
  baseURL: API_BASE_URL,
  timeout: API_CONFIG.timeout,
});


request.interceptors.request.use(
  (config) => {
    const token = getToken();
    if (token) {
      config.headers[TOKEN_HEADER] = token;
    }
    watch(config);
    return config;
  },
  (error) => {
    return Promise.reject(error);
  }
);


request.interceptors.response.use(
  (response) => {
    settle(response.config, true);
    const res = response.data;

    if (res.code === 1) {
      return res;
    }

    toast.error(res.msg || 'Request failed');
    return Promise.reject(new Error(res.msg || 'Request failed'));
  },
  (error) => {
    settle(error.config, (error.response?.status ?? 500) < 500);
    if (error.response?.status === 401) {


      removeToken();
      window.dispatchEvent(new Event(AUTH_EXPIRED_EVENT));

      const url = error.config?.url || '';
      const publicApis = ['/user/category/list', '/user/dish/list', '/user/setmeal/list', '/user/shop/status', '/user/shoppingCart'];
      const isPublicApi = publicApis.some(api => url.includes(api));

      if (!isPublicApi) {
        toast.error('Please login to continue');
      }
    } else {

      if (error.response?.status === 500) {
        toast.error('Server error, please try again later');
      } else if (error.code === 'ECONNABORTED' || error.code === 'ETIMEDOUT') {
        toast.error('The server is taking too long to respond. Please refresh in a moment.');
      } else if (error.message === 'Network Error') {
        toast.error('Network error, please check your connection');
      } else {
        toast.error(error.message || 'Request failed');
      }
    }
    return Promise.reject(error);
  }
);

export default request;
