from core.intelligence.registry import registry
from core.intelligence import tools as t

registry.ensure_loaded(full=True)
for c in registry.inventory(full=True):
    m = t._CONFIRM.search(c["name"] or "")
    if m:
        print(c["id"], "|", c["name"], "| match=", m.group(0))
