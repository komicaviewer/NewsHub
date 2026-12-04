---
meta:
  title: "How do I debug a rejected NewsHub extension?"
  navLabel: "Troubleshooting Extensions"
  category: "Extensions"
  contentType: "Troubleshooting"
  contentPlan: "docs/plans/third-party-extension-docs-plan.md"
---

# How do I debug a rejected NewsHub extension?

This guide maps NewsHub rejection messages to concrete checks.

## NewsHub cannot add or refresh a repository

Open `<base URL>/repo.json` and `<base URL>/index.min.json` in a browser. Both must return JSON without a redirect, and every index entry needs `pkg` and `apkName`. For a private GitHub repository, confirm the branch, subdirectory, and the token's Contents: read access.

## A broker request is denied

The broker checks transport safety, not a host list:

- `source_read` operation name
- Method, limited to `GET` or `HEAD`, with no body
- HTTPS on port 443, without user info or an Internet Protocol (IP) literal
- A host whose DNS answers are all globally routable
- No `Cookie`, `Authorization`, `Host`, or other Host-owned header

## Images or external links do not open

NewsHub loads image and video URLs directly and opens only `http` or `https` links. Image and video requests carry no Source cookies, so an endpoint that requires the login session cannot be displayed.

## Login opens but the session remains signed out

Confirm that `AuthSpec.WebCookie` includes the login host, cookie origins, and required cookie domains. Set `javaScriptEnabled` only when the login page needs it.

Call `validateSession` against a protected endpoint. If the website binds cookies to User-Agent, implement `WebLoginUserAgentProvider` and use that value for Source requests.
