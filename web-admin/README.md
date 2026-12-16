# Web Admin
Next.js/TypeScript Panchayat console for grievances, assignments, notices, verified corpus moderation, and analytics.

## Local commands
```bash
cd web-admin
corepack pnpm install --frozen-lockfile
corepack pnpm dev
corepack pnpm lint && corepack pnpm test && corepack pnpm build
```

Use Node.js 22 (`.nvmrc`) and pnpm 9.15.4 (`packageManager`) through Corepack; see the [toolchain matrix](../docs/dev/TOOLCHAIN_MATRIX.md). The browser API origin is compiled into the app using `NEXT_PUBLIC_API_BASE_URL`. Set it before building and allow the deployed web-admin origin in backend `CORS_ORIGINS`. Never put backend/database/storage/AI secrets in `NEXT_PUBLIC_*` variables. For Render deployment and production build checks, see [Deployment Guide](../docs/dev/DEPLOYMENT.md).
