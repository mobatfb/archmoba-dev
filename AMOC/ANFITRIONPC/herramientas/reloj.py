"""La hora se obtiene del perfil de Windows que ejecuta el anfitrión."""
from datetime import datetime


def consultar():
    ahora = datetime.now().astimezone()
    return {"fecha": ahora.date().isoformat(), "hora": ahora.strftime("%H:%M:%S"),
            "zona": ahora.tzname(), "iso": ahora.isoformat(timespec="seconds")}
