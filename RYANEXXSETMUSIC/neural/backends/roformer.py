"""Optional local licensed checkpoint. Not a drop-in four-stem model."""
from pathlib import Path
from .common import files_hash
def run(req):
    from audio_separator.separator import Separator
    checkpoint=Path(req["checkpoint"]).resolve();config=Path(req["config"]).resolve()
    if not checkpoint.is_file() or not config.is_file() or checkpoint.parent!=config.parent:
        raise ValueError("Approved local checkpoint and matching config required")
    folder=Path(req["folder"]);folder.mkdir(parents=True,exist_ok=True)
    sep=Separator(model_file_dir=str(checkpoint.parent),output_dir=str(folder),output_format="WAV")
    sep.load_model(model_filename=checkpoint.name)
    outputs=[Path(x) for x in sep.separate(req["source"])]
    outputs=[x if x.is_absolute() else folder/x for x in outputs]
    if len(outputs)!=2 or not all(x.is_file() for x in outputs):raise ValueError("Expected two separated stems")
    vocal=[p for p in outputs if "vocals" in p.name.lower() and "instrumental" not in p.name.lower()]
    if len(vocal)!=1:raise ValueError("Cannot identify isolated vocals")
    return {"status":"separated","model":checkpoint.name,"tracks":{"other":str(next(p for p in outputs if p!=vocal[0])),"vocals":str(vocal[0])},
            "weight_hashes":files_hash([checkpoint,config])}
