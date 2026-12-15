# Web Admin
Next.js/TypeScript Panchayat console for grievances, assignments, notices, verified corpus moderation, and analytics.

## Local commands
```bash
cd web-admin
pnpm install --frozen-lockfile
pnpm dev
pnpm lint && pnpm test && pnpm build
```

The browser API origin is compiled into the app using `NEXT_PUBLIC_API_BASE_URL`. Set it before building and allow the deployed web-admin origin in backend `CORS_ORIGINS`. Never put backend/database/storage/AI secrets in `NEXT_PUBLIC_*` variables. For Render deployment and production build checks, see [Deployment Guide](../docs/dev/DEPLOYMENT.md).
