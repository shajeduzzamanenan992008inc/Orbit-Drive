"""
Bake the ultra avatar: geometry (SDF union meshed at two resolutions), per-vertex
lighting/rig data, the design textures and the landmarks, into core/head_ultra.npz.

    python tools/build_ultra_head.py          (needs numpy, scipy, scikit-image)

The slow part (the RBF face surface) is cached in tools/.cache; delete it to rebuild
from the canonical face model.
"""
from __future__ import annotations
import pickle, sys, time
from pathlib import Path
import numpy as np

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE)); sys.path.insert(0, str(HERE.parent / "core"))
from headsdf import FaceField, band_mesh, mesh_sdf, sdf_normals, sstep, load_canonical  # noqa: E402
from rbfhead import RBF, build_constraints, stylise, LIPS_IN  # noqa: E402
from bodysdf import RbfGrid, head_sdf_factory  # noqa: E402
import design  # noqa: E402

OUT = HERE.parent / "core" / "head_ultra.npz"
CACHE = HERE / ".cache"; CACHE.mkdir(exist_ok=True)
H_HEAD, H_BUST = 0.02, 0.025


def log(*a):
    print("[build]", *a, flush=True)


def get_rbf_grid():
    f = CACHE / "rbf_grid.npz"
    if f.exists():
        d = np.load(f)
        g = RbfGrid.__new__(RbfGrid)
        g.vol, g.lo, g.h = d["vol"], d["lo"], float(d["h"]); g.shape = g.vol.shape
        return g
    log("fitting RBF face surface (one-off, ~1 min)")
    ff = FaceField()
    C, v, _ = build_constraints(ff)
    g = RbfGrid(RBF(C, v), (-1.1, -1.75, -1.2), (1.1, 1.2, 0.95), h=0.02)
    np.savez_compressed(f, vol=g.vol, lo=g.lo, h=g.h)
    return g


def project_to_surface(S, P, iters=4):
    P = P.astype(np.float64).copy()
    for _ in range(iters):
        e = 0.004
        g = np.stack([S(P + np.array(d) * e) - S(P - np.array(d) * e) for d in ((1, 0, 0), (0, 1, 0), (0, 0, 1))], -1) / (2 * e)
        gn = np.maximum((g * g).sum(1, keepdims=True), 1e-9)
        P -= S(P)[:, None] * g / gn
    return P


def smooth_normals(V, F, N, iters=2, lam=0.6):
    import scipy.sparse as sp
    n = len(V)
    i = np.concatenate([F[:, 0], F[:, 1], F[:, 2], F[:, 1], F[:, 2], F[:, 0]])
    j = np.concatenate([F[:, 1], F[:, 2], F[:, 0], F[:, 0], F[:, 1], F[:, 2]])
    A = sp.coo_matrix((np.ones(len(i)), (i, j)), shape=(n, n)).tocsr()
    A.data[:] = 1.0
    deg = np.asarray(A.sum(1)).ravel()
    N = N.astype(np.float64)
    for _ in range(iters):
        N = (1 - lam) * N + lam * (A @ N) / np.maximum(deg, 1)[:, None]
        N /= np.maximum(np.linalg.norm(N, axis=1, keepdims=True), 1e-9)
    return N.astype(np.float32)


def ao_at(S, V, N, strength=1.0):
    ds = np.array([0.03, 0.07, 0.13, 0.22]); wt = np.array([0.40, 0.30, 0.20, 0.10])
    occ = np.zeros(len(V))
    for d, w in zip(ds, wt):
        occ += w * np.clip((d - S(V + N * d)) / d, 0.0, 1.0)
    return np.clip(1.0 - strength * occ, 0.0, 1.0).astype(np.float32)


def main():
    t0 = time.perf_counter()
    grid = get_rbf_grid()
    S, comps = head_sdf_factory(grid)

    # ── landmarks first (the lip curve feeds the texture) ────────────────────────
    Vc, Fc = load_canonical()
    Vs = stylise(Vc)
    ring = np.array(LIPS_IN)
    lo_ring = list(ring[:10]) + [ring[10]]
    up_ring = list(ring[10:]) + [ring[0]]
    lo_pts = project_to_surface(S, Vs[lo_ring]); up_pts = project_to_surface(S, Vs[up_ring])
    lo_pts = lo_pts[np.argsort(lo_pts[:, 0])]; up_pts = up_pts[np.argsort(up_pts[:, 0])]
    # the lip line: mean of both arcs, as a smooth curve y_m(x)
    xs = np.concatenate([lo_pts[:, 0], up_pts[:, 0]]); ys = np.concatenate([lo_pts[:, 1], up_pts[:, 1]])
    co = np.polyfit(xs, ys, 4)
    xw = np.abs(xs).max()
    log("mouth half-width %.3f  y_m(0)=%.3f" % (xw, np.polyval(co, 0)))
    lx = np.linspace(-xw, xw, 40)
    lip_curve = np.stack([lx, np.polyval(co, lx)], 1)

    # eyes
    eye_xy = np.array([[-0.295, -0.108], [0.295, -0.108]])
    eye_pts = project_to_surface(S, np.c_[eye_xy, np.full(2, 0.5)], iters=6)  # slides along the gradient

    def ym(x):
        a = np.minimum(np.abs(x), xw)
        return np.polyval(co, a) - 0.05 * np.maximum(np.abs(x) - xw, 0.0)

    # ── meshes ─────────────────────────────────────────────────────────────────
    log("meshing head @ %.3f" % H_HEAD)
    vA, fA = mesh_sdf(S, (-1.06, -1.42, -1.10), (1.06, 1.15, 0.95), H_HEAD)
    log("  head verts %d tris %d  (%.0fs)" % (len(vA), len(fA), time.perf_counter() - t0))
    log("meshing bust @ %.3f" % H_BUST)
    vB, fB = mesh_sdf(S, (-2.15, -2.60, -1.00), (2.15, -1.22, 0.80), H_BUST)
    # static layer only needs what the fixed camera can see
    nB = np.cross(vB[fB[:, 1]] - vB[fB[:, 0]], vB[fB[:, 2]] - vB[fB[:, 0]])
    cB = vB[fB].mean(1)
    keepB = (nB[:, 2] > -0.30 * np.linalg.norm(nB, axis=1)) & (cB[:, 2] > -0.55)
    fB = fB[keepB]
    used = np.unique(fB); remap = -np.ones(len(vB), np.int64); remap[used] = np.arange(len(used))
    vB, fB = vB[used], remap[fB].astype(np.int32)
    log("  bust verts %d tris %d" % (len(vB), len(fB)))

    nA = sdf_normals(S, vA, e=0.004); nB_ = sdf_normals(S, vB, e=0.008)
    aoA = ao_at(S, vA.astype(float), nA.astype(float), 1.15)
    aoB = ao_at(S, vB.astype(float), nB_.astype(float), 1.0)

    # ── rig weights for the dynamic mesh ───────────────────────────────────────
    x, y, z = vA[:, 0], vA[:, 1], vA[:, 2]
    rot_w = sstep(-1.38, -0.95, y).astype(np.float32)
    ymx = ym(x)
    jaw_w = (sstep(ymx + 0.024, ymx - 0.024, y) * sstep(-0.30, 0.10, z) * sstep(0.74, 0.64, np.abs(x)) * sstep(-1.14, -0.99, y))
    brow_w = (np.exp(-(((y - 0.04) / 0.085) ** 2)) * sstep(0.0, 0.30, z) * np.exp(-((x / 0.56) ** 6)))
    lip_w = (np.exp(-(((y - np.polyval(co, 0)) / 0.13) ** 2) - (x / 0.30) ** 2) * sstep(0.10, 0.45, z))
    corner = 1.0 - 0.65 * sstep(0.55 * xw, 1.15 * xw, np.abs(x)) * np.exp(-(((y - ymx) / 0.10) ** 2))
    jaw_w = jaw_w * corner
    # ── textures ───────────────────────────────────────────────────────────────
    log("rasterising design textures")
    F = design.build_front(lip_curve=lip_curve)
    Sd = design.build_side()

    np.savez_compressed(
        OUT,
        # dynamic mesh (head, cups, upper neck)
        vA=vA, nA=nA, fA=fA, aoA=aoA, rotA=rot_w,
        jawA=jaw_w.astype(np.float32), browA=brow_w.astype(np.float32), lipA=lip_w.astype(np.float32),
        # static mesh (chest, shoulders, lower neck)
        vB=vB, nB=nB_, fB=fB, aoB=aoB,
        # textures
        texF=F.to_uint8(), texF_box=np.array([F.x0, F.x1, F.y0, F.y1, F.res]),
        texS=Sd.to_uint8(), texS_box=np.array([Sd.x0, Sd.x1, Sd.y0, Sd.y1, Sd.res]),
        # landmarks
        eye_c=eye_pts.astype(np.float32), mouth_lo=lo_pts.astype(np.float32), mouth_up=up_pts.astype(np.float32),
        lip_coef=co, lip_xw=np.array([xw]),
    )
    log("saved %s  (%.1f MB)  total %.0fs" % (OUT, OUT.stat().st_size / 1e6, time.perf_counter() - t0))


if __name__ == "__main__":
    main()
