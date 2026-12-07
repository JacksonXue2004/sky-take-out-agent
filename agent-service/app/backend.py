"""Calls the Spring Boot backend on behalf of one signed-in customer."""
import httpx

# The header the backend reads the customer token from (sky.jwt.user-token-name).
USER_TOKEN_HEADER = "authentication"


class BackendError(Exception):
    """The backend refused or failed a request. The message is safe to show to the model."""


class Backend:
    """The Spring Boot API, called with one customer's short-lived token.

    Spring Boot answers {"code": 1, "data": ...} on success and {"code": 0, "msg": "..."} when it
    refuses a request, both with HTTP 200. HTTP 401 means the token is missing or expired.
    """

    def __init__(self, http: httpx.AsyncClient, user_token: str):
        self._http = http
        self._headers = {USER_TOKEN_HEADER: user_token}

    async def get(self, path: str, **params):
        return await self._request("GET", path, params=params or None)

    async def put(self, path: str, body: dict):
        return await self._request("PUT", path, json=body)

    async def _request(self, method: str, path: str, **kwargs):
        try:
            response = await self._http.request(method, path, headers=self._headers, **kwargs)
        except httpx.HTTPError as e:
            raise BackendError(f"the restaurant system did not answer ({type(e).__name__})") from e
        if response.status_code == 401:
            raise BackendError("the customer's session has expired; ask them to sign in again")
        if response.status_code >= 400:
            raise BackendError(f"the restaurant system answered HTTP {response.status_code}")
        result = response.json()
        if result.get("code") != 1:
            raise BackendError(result.get("msg") or "the restaurant system refused the request")
        return result.get("data")
