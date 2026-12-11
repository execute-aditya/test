from fastapi import Depends, FastAPI, status
from fastapi.middleware.cors import CORSMiddleware
from fastapi.middleware.gzip import GZipMiddleware
from fastapi.responses import JSONResponse
from sqlalchemy import text
from sqlalchemy.ext.asyncio import AsyncSession
from app.core.database import get_db
from app.modules.alerts.router import router as alerts_router
from app.modules.auth.router import router as auth_router
from app.modules.groups.router import router as groups_router
from app.modules.locations.router import router as locations_router
from app.modules.routing.router import router as routing_router
from app.modules.trips.router import router as trips_router
from app.modules.trips.summary_router import router as summary_router
from app.modules.trips.sync_router import router as sync_router

app = FastAPI(title="WaySync API", version="0.2.0")

app.add_middleware(GZipMiddleware, minimum_size=500)
app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

app.include_router(auth_router, prefix="/v1")
app.include_router(groups_router, prefix="/v1")
app.include_router(trips_router, prefix="/v1")
app.include_router(sync_router, prefix="/v1")
app.include_router(summary_router, prefix="/v1")
app.include_router(locations_router, prefix="/v1")
app.include_router(routing_router, prefix="/v1")
app.include_router(alerts_router, prefix="/v1")


@app.get("/health")
async def health() -> dict[str, str]:
    return {"status": "ok"}


@app.get("/v1/health")
async def v1_health(db: AsyncSession = Depends(get_db)):
    try:
        await db.execute(text("SELECT 1"))
        return {"status": "ok", "database": "supabase_connected"}
    except Exception as exc:
        return JSONResponse(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            content={"status": "error", "database": "unreachable", "detail": str(exc)},
        )
