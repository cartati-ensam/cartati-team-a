# merchant-web

Angular 17+ app: demo shop + payment page, simulated terminal (card entry, QR scan), merchant space. One app, lazy-loaded routes per area.

Not part of the Maven build — built by npm in `.github/workflows/frontend-merchant-web.yml`.

## Generate the project (once, from `frontend/`)

```bash
cd frontend
rm merchant-web/README.md
npx @angular/cli@17 new merchant-web --routing --style=scss --skip-git
```

Then calls go through the gateway only (`http://localhost:8080/api/...`), never directly to a service.
