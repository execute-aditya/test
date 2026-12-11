from fastapi import FastAPI
from app.modules.auth.router import router as auth_router
from app.modules.groups.router import router as groups_router

app = FastAPI(title="WaySync API", version="0.2.0")

app.include_router(auth_router, prefix="/v1")
app.include_router(groups_router, prefix="/v1")


@app.get("/health")
async def health() -> dict[str, str]:
    return {"status": "ok"}
