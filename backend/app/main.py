from fastapi import FastAPI
from app.modules.alerts.router import router as alerts_router
from app.modules.auth.router import router as auth_router
from app.modules.groups.router import router as groups_router
from app.modules.locations.router import router as locations_router
from app.modules.routing.router import router as routing_router
from app.modules.trips.router import router as trips_router
from app.modules.trips.summary_router import router as summary_router
from app.modules.trips.sync_router import router as sync_router

app = FastAPI(title="WaySync API", version="0.2.0")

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
