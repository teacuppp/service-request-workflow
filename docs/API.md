# API reference

This documents the Day 6 Writer workflow. Browser requests use paths relative to the application origin. JSON writes send `Content-Type: application/json` and the current CSRF header returned by `GET /api/session`. Form posts include the session's CSRF form field. Use the Session API again after signing in to obtain the current token.

| Method and path | Authentication, authorization and CSRF | Input | Success | Errors and boundaries |
| --- | --- | --- | --- | --- |
| `GET /login` | Public form | None | `200` HTML with CSRF field, `Cache-Control: no-store` | A failed sign-in redirect shows an error on this page. |
| `POST /login` | Pre-login session and CSRF form field | Form `username`, `password`, `_csrf` | `302` to `/`, with session ID rotation | `403` missing or invalid CSRF. Bad credentials redirect to `/login?error`. |
| `GET /`, `GET /tickets/new`, `GET /tickets/{id}` | Signed-in page navigation | Numeric detail ID where applicable | `200` React HTML in a packaged build | Anonymous navigation redirects to sign-in. Ticket ownership is enforced by the data API. |
| `GET /assets/{file}` | Public static asset | Built asset name | `200` JS or CSS | `404` missing asset. |
| `GET /api/session` | Signed-in actor | None | `200` session metadata, `Cache-Control: no-store` | `401` if anonymous or signed out. |
| `GET /api/categories` | Signed-in requester or administrator, Writer profile | None | `200` array of `{id,name}`, sorted by name | Available in the Writer profile. |
| `GET /api/tickets` | Signed-in requester or administrator | None | `200` array of tickets. Requesters see their own, administrators see all | `401` when anonymous. |
| `POST /api/tickets` | Requester and current CSRF header | JSON `{title,description,categoryId}` | `201` with ticket and `Location: /api/tickets/{id}` | `400` invalid fields, unknown category or extra fields. `403` for insufficient role or CSRF rejection. |
| `GET /api/tickets/{id}` | Requester as owner or administrator | Positive ticket ID | `200` ticket | `400` invalid ID. `404` absent or outside the owner's scope. |
| `GET /api/tickets/{id}/history` | Requester as owner or administrator | Positive ticket ID | `200` history array, empty when there are no events | `400` invalid ID. `404` absent or outside the owner's scope. |
| `PATCH /api/tickets/{id}/status` | Administrator and current CSRF header | JSON `{status}` | `200` updated ticket | `400` invalid data, `403` role or CSRF rejection, `404` absent, `409` invalid transition. |
| `GET /logout` | Signed-in actor | None | `200` confirmation form with CSRF field | GET confirmation leaves the session active. |
| `POST /logout` | Current session and form CSRF value | Form `_csrf` | `302` to `/login?logout` and invalidation | `403` missing CSRF. Subsequent protected API calls return `401`. |

### Response and validation fields

- Session metadata contains `actorId`, `role` (`REQUESTER` or `ADMINISTRATOR`) and `csrf` with `parameterName`, `headerName` and `token`. `writerProfile` is present and true for the Writer flow.
- A ticket contains `id`, `title`, `description`, `categoryId`, `createdBy`, `status` and `createdAt`.
- A history entry contains `id`, `ticketId`, `changedBy`, `fromStatus`, `toStatus` and `changedAt`. The API orders history newest first.
- Creation accepts nonblank title and description and a positive category ID. Limits are 200 and 10,000 characters respectively. The server determines the owner and starts the ticket in New status.
- Status values are New, In Progress and Resolved. A well-formed but disallowed transition yields a problem response with `fromStatus` and `toStatus`. Field validation can include an `errors` map.
