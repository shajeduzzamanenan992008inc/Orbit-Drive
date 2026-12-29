"""
Head surface as one smooth implicit function (triharmonic RBF, Hermite-style):
the canonical face vertices (position + normal) pin the face, a hand-shaped target
skull supplies the cranium/jaw samples everywhere else, and the RBF joins them
with no seam — there is no 'mask' and no 'egg', just one C2 surface.
"""
from __future__ import annotations
import sys, time
from pathlib import Path
import numpy as np
from scipy.spatial.distance import cdist

sys.path.insert(0, str(Path(__file__).resolve().parent))
from headsdf import (FaceField, load_canonical, sd_egg, sd_capsule, sd_ellipsoid, smin, smax,
                     sstep, mesh_sdf, sdf_normals, grid_eval)


# ── target skull (only used to give the RBF something sensible away from the face)
def target_head(p, P=None):
    P = P or dict(cy=0.14, cz=-0.22, Rx=0.72, Ry=0.86, Rzf=0.60, Rzb=0.80)
    cran = sd_egg(p, P['cy'], P['cz'], P['Rx'], P['Ry'], P['Rzf'], P['Rzb'])
    # lower face: a rounded wedge — wide at the cheekbones, narrowing to the chin
    jaw = None
    for s in (-1, 1):
        a = np.array([0.0, -0.90, 0.22])            # chin
        g = np.array([s * 0.44, -0.66, -0.14])      # gonion (jaw angle)
        c = np.array([s * 0.54, -0.22, -0.30])      # condyle, just in front of the ear
        body = sd_capsule(p, a, g, 0.17, 0.15)
        ramus = sd_capsule(p, g, c, 0.15, 0.13)
        part = smin(body, ramus, 0.10)
        jaw = part if jaw is None else smin(jaw, part, 0.10)
    cheek = sd_ellipsoid(p, (0.0, -0.42, -0.04), (0.52, 0.40, 0.44))
    low = smin(jaw, cheek, 0.20)
    return smin(cran, low, 0.22)


class RBF:
    """f(p) = sum w_i |p - c_i|^3 + a0 + a . p   (triharmonic, C2, no parameters)"""
    def __init__(self, C, v, lam=4e-4):
        n = len(C)
        A = cdist(C, C) ** 3
        A[np.diag_indices(n)] += lam
        Pm = np.hstack([np.ones((n, 1)), C])
        M = np.zeros((n + 4, n + 4))
        M[:n, :n] = A; M[:n, n:] = Pm; M[n:, :n] = Pm.T
        rhs = np.concatenate([v, np.zeros(4)])
        sol = np.linalg.solve(M, rhs)
        self.C, self.w, self.a = C, sol[:n], sol[n:]

    def __call__(self, P, chunk=2500):
        P = np.asarray(P, float)
        sh = P.shape[:-1]
        Q = P.reshape(-1, 3)
        out = np.empty(len(Q))
        for i in range(0, len(Q), chunk):
            q = Q[i:i + chunk]
            out[i:i + chunk] = (cdist(q, self.C) ** 3) @ self.w + self.a[0] + q @ self.a[1:]
        return out.reshape(sh).astype(np.float32)


def _rbf_grad(self, P, chunk=2500):
    P = np.asarray(P, float).reshape(-1, 3)
    out = np.empty((len(P), 3))
    for i in range(0, len(P), chunk):
        q = P[i:i + chunk]
        R = cdist(q, self.C)
        Rw = R * self.w[None, :]
        out[i:i + chunk] = 3.0 * (q * Rw.sum(1)[:, None] - Rw @ self.C) + self.a[1:]
    return out


RBF.grad = _rbf_grad


EYE_L = [33, 7, 163, 144, 145, 153, 154, 155, 133, 173, 157, 158, 159, 160, 161, 246]
EYE_R = [263, 249, 390, 373, 374, 380, 381, 382, 362, 398, 384, 385, 386, 387, 388, 466]
LIPS_IN = [78, 95, 88, 178, 87, 14, 317, 402, 318, 324, 308, 415, 310, 311, 312, 13, 82, 81, 80, 191]


def stylise(V):
    """Refine the average face towards the slimmer, finer android in the reference:
    smaller overall, narrower nose, narrower jaw, softer brow. Smooth warps only."""
    V = V.copy()
    piv = np.array([0.0, -1.0, 0.30])
    V = piv + (V - piv) * np.array([1.0, 0.89, 0.95])           # chin fixed; eyes land at ~-0.1 like the reference
    x, y, z = V[:, 0], V[:, 1], V[:, 2]
    wn = np.exp(-((x / 0.30) ** 2 + ((y + 0.30) / 0.34) ** 2)) * (z > 0.30)     # nose
    V[:, 0] *= 1.0 - 0.15 * wn
    V[:, 2] -= 0.030 * wn * np.clip((z - 0.30) / 0.3, 0, 1)
    wj = (1.0 - sstep(-0.45, -0.85, y)) * 0 + sstep(-0.35, -0.85, y)            # lower face
    V[:, 0] *= 1.0 - 0.07 * wj
    wb = np.exp(-(((y - 0.19) / 0.07) ** 2)) * (z > 0.25)                        # brow ridge
    V[:, 2] -= 0.014 * wb
    wm = np.exp(-(((y + 0.56) / 0.10) ** 2 + (x / 0.28) ** 2)) * (z > 0.3)       # mouth width
    V[:, 0] *= 1.0 - 0.08 * wm
    return V


def _smooth_regions(V, F, regions, iters):
    """Selective Laplacian smoothing on the canonical mesh (keeps topology)."""
    n = len(V)
    nb = [[] for _ in range(n)]
    for a, b, c in F:
        nb[a] += [b, c]; nb[b] += [a, c]; nb[c] += [a, b]
    nb = [np.unique(x) for x in nb]
    V = V.copy()
    for idx, k in zip(regions, iters):
        idx = np.asarray(idx)
        for _ in range(k):
            Vn = V.copy()
            for i in idx:
                Vn[i] = 0.5 * V[i] + 0.5 * V[nb[i]].mean(0)
            V = Vn
    return V


def build_constraints(ff: FaceField, delta_face=0.028, delta_skull=0.05, extra_face=None,
                      stylize=True, drop_inner_lips=True):
    V, F = load_canonical()
    if stylize:
        V = stylise(V)
        # ring of vertices around the mouth and eyes (lips/lids are too crisp for a
        # 0.02 grid and shimmer as ripples): relax them a little
        V0 = V
        mouth = np.flatnonzero((np.abs(V0[:, 0]) < 0.34) & (V0[:, 1] < -0.40) & (V0[:, 1] > -0.80) & (V0[:, 2] > 0.2))
        eyes = np.flatnonzero((np.abs(V0[:, 0]) > 0.08) & (np.abs(V0[:, 0]) < 0.45) & (np.abs(V0[:, 1] - (-0.06)) < 0.14) & (V0[:, 2] > 0.1))
        V = _smooth_regions(V0, F, [mouth, eyes], [4, 3])
    fn = np.cross(V[F[:, 1]] - V[F[:, 0]], V[F[:, 2]] - V[F[:, 0]])
    vn = np.zeros_like(V)
    for k in range(3):
        np.add.at(vn, F[:, k], fn)
    vn /= np.maximum(np.linalg.norm(vn, axis=1, keepdims=True), 1e-9)
    if drop_inner_lips:
        keepv = np.ones(len(V), bool); keepv[LIPS_IN] = False; keepv[EYE_L] = False; keepv[EYE_R] = False
        V, vn = V[keepv], vn[keepv]
    if extra_face is not None:
        V, vn = extra_face(V, vn)

    pts, val = [], []
    def add(p, n, d):
        pts.extend([p, p + n * d, p - n * d])
        val.extend([np.zeros(len(p)), np.full(len(p), d), np.full(len(p), -d)])
    from scipy.spatial import cKDTree
    nn = cKDTree(V).query(V, k=2)[0][:, 1]
    d_i = np.minimum(delta_face, 0.33 * nn)
    pts.extend([V, V + vn * d_i[:, None], V - vn * d_i[:, None]])
    val.extend([np.zeros(len(V)), d_i, -d_i])

    # skull samples from the target, away from the face
    sv, sf = mesh_sdf(target_head, (-1.0, -1.2, -1.15), (1.0, 1.15, 0.85), 0.085)
    sn = sdf_normals(target_head, sv)
    d_out = ff.sd_at(sv[:, 0], sv[:, 1])
    near_face = (d_out < 0.13) & (sv[:, 2] > -0.38)
    keep = ~near_face
    add(sv[keep].astype(float), sn[keep].astype(float), delta_skull)

    # interior anchors + far field
    rng = np.random.default_rng(3)
    ip = rng.uniform([-0.5, -0.8, -0.7], [0.5, 0.7, 0.3], (400, 3))
    ip = ip[target_head(ip) < -0.28]
    pts.append(ip); val.append(target_head(ip))
    ang = rng.normal(size=(90, 3)); ang /= np.linalg.norm(ang, axis=1, keepdims=True)
    far = ang * np.array([1.9, 2.1, 1.9]) + np.array([0, -0.1, -0.2])
    pts.append(far); val.append(np.full(len(far), 1.0))
    C = np.vstack(pts); v = np.concatenate(val)
    return C, v, int(keep.sum())
