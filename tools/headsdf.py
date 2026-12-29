"""
Build-time geometry for the ultra avatar: a signed-distance model of a human head,
whose face is the MediaPipe canonical face (measured human anatomy) and whose
cranium, jaw, neck, ears and shoulders are modelled around it.

NOT imported at runtime — `build_ultra_head.py` bakes the result into
`core/head_ultra.npz`.
"""
from __future__ import annotations

import collections
import sys
from pathlib import Path

import numpy as np
from scipy import ndimage as ndi

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "core"))
from avatar_raster import rasterize  # noqa: E402

ROOT = Path(__file__).resolve().parents[1]
S_FACE = 0.084          # canonical model units -> head half-heights
Y0 = 2.5                # canonical y that lands on y = 0 (chin -> -1)

# ──────────────────────────────────────────────────────────────────────────────
#  canonical face
# ──────────────────────────────────────────────────────────────────────────────


def load_canonical():
    V, F = [], []
    for line in (ROOT / "core" / "face_model.obj").read_text().splitlines():
        if line.startswith("v "):
            V.append([float(x) for x in line.split()[1:4]])
        elif line.startswith("f "):
            F.append([int(t.split("/")[0]) - 1 for t in line.split()[1:4]])
    V = np.array(V, np.float64)
    F = np.array(F, np.int64)
    V[:, 1] -= Y0
    V *= S_FACE
    fn = np.cross(V[F[:, 1]] - V[F[:, 0]], V[F[:, 2]] - V[F[:, 0]])
    cen = V[F].mean(1) - np.array([0, 0, -0.4])
    if ((fn * cen).sum(1) > 0).mean() < 0.5:
        F = F[:, [0, 2, 1]]
    return V, F


class FaceField:
    """Canonical face as a smooth height field z = F(x, y) plus its outline."""

    def __init__(self, h=0.004, blur=0.011):
        V, F = load_canonical()
        self.V, self.F = V, F
        self.h = h
        self.x0, self.x1 = -0.80, 0.80
        self.y0, self.y1 = -1.12, 0.62
        W = int(round((self.x1 - self.x0) / h)) + 1
        H = int(round((self.y1 - self.y0) / h)) + 1
        self.W, self.H = W, H
        xs = (V[:, 0] - self.x0) / h
        ys = (self.y1 - V[:, 1]) / h
        ones = np.ones(len(V), np.float32)
        vb = rasterize(xs.astype(np.float32), ys.astype(np.float32), ones, F, W, H, cull=False)
        z = np.zeros(W * H)
        zv = V[:, 2][F]
        z[vb["pix"]] = (vb["b0"] * zv[vb["tri"], 0] + vb["b1"] * zv[vb["tri"], 1]
                        + vb["b2"] * zv[vb["tri"], 2])
        mask = np.zeros(W * H, bool)
        mask[vb["pix"]] = True
        z = z.reshape(H, W)
        mask = mask.reshape(H, W)
        # fill the mouth/eye pinholes the raster can leave, keep outline clean
        mask = ndi.binary_closing(mask, iterations=2)
        mask = ndi.binary_fill_holes(mask)
        # extrapolate z beyond the outline (nearest value) so blurring is not
        # dragged to zero at the edge
        idx = ndi.distance_transform_edt(~mask, return_distances=False, return_indices=True)
        zf = z[idx[0], idx[1]]
        zf = ndi.gaussian_filter(zf, blur / h)
        self.z = zf
        self.mask = mask
        # signed distance to the outline in head units (negative inside)
        din = ndi.distance_transform_edt(mask) * h
        dout = ndi.distance_transform_edt(~mask) * h
        self.sd = dout - din

    def _sample(self, grid, x, y, order=1):
        gx = (x - self.x0) / self.h
        gy = (self.y1 - y) / self.h
        return ndi.map_coordinates(grid, [gy, gx], order=order, mode="nearest")

    def z_at(self, x, y):
        return self._sample(self.z, x, y)

    def sd_at(self, x, y):
        return self._sample(self.sd, x, y)


# ──────────────────────────────────────────────────────────────────────────────
#  SDF helpers (p is (..., 3))
# ──────────────────────────────────────────────────────────────────────────────

def smin(a, b, k):
    h = np.clip(0.5 + 0.5 * (b - a) / k, 0.0, 1.0)
    return b * (1 - h) + a * h - k * h * (1 - h)


def smax(a, b, k):
    return -smin(-a, -b, k)


def sstep(e0, e1, x):
    t = np.clip((x - e0) / (e1 - e0), 0.0, 1.0)
    return t * t * (3 - 2 * t)


def sd_ellipsoid(p, c, R):
    q = p - np.asarray(c)
    R = np.asarray(R)
    k0 = np.linalg.norm(q / R, axis=-1)
    k1 = np.linalg.norm(q / (R * R), axis=-1)
    return np.where(k1 > 1e-9, k0 * (k0 - 1.0) / np.maximum(k1, 1e-9), -np.min(R))


def sd_capsule(p, a, b, ra, rb=None):
    """Round cone / capsule between a and b with radii ra, rb."""
    if rb is None:
        rb = ra
    a = np.asarray(a, float)
    b = np.asarray(b, float)
    pa = p - a
    ba = b - a
    t = np.clip((pa @ ba) / (ba @ ba), 0.0, 1.0)
    return np.linalg.norm(pa - t[..., None] * ba, axis=-1) - (ra + (rb - ra) * t)


def sd_torus_x(p, c, R, r):
    """Torus whose axis is the x axis."""
    q = p - np.asarray(c)
    return np.hypot(np.hypot(q[..., 1], q[..., 2]) - R, q[..., 0]) - r


# ──────────────────────────────────────────────────────────────────────────────
#  head model (v1 prototype)
# ──────────────────────────────────────────────────────────────────────────────

class Head:
    def __init__(self, ff: FaceField, theta=None, fade=0.11, steep=(2.4, 4.2)):
        self.ff = ff
        self.theta = np.load(ROOT / "out" / "base_theta.npy") if theta is None else np.asarray(theta)
        gy, gx = np.gradient(ff.z, ff.h)
        g = np.hypot(gx, gy)
        self.inv_norm = 1.0 / np.sqrt(1.0 + g * g)
        # where the face is steep (sides of the nose, cheeks turning away) a height
        # field is a poor description; let the smooth base take over there
        self.w_slope = ndi.gaussian_filter(sstep(steep[1], steep[0], g), 0.012 / ff.h)
        self.fade = fade

    def base(self, p):
        return base_sdf(p, self.theta)

    def skin(self, p):
        ff = self.ff
        x, y, z = p[..., 0], p[..., 1], p[..., 2]
        base = self.base(p)
        zF = ff.z_at(x, y)
        inv = ff._sample(self.inv_norm, x, y)
        fF = (z - zF) * inv
        d = ff.sd_at(x, y)
        w = sstep(0.0, -self.fade, d) * sstep(-0.50, -0.30, z) * ff._sample(self.w_slope, x, y)
        return w * fF + (1.0 - w) * base


def grid_eval(fn, lo, hi, h, chunk=400000):
    """Evaluate fn on a regular grid -> volume indexed [ix, iy, iz]."""
    xs = np.arange(lo[0], hi[0] + 1e-9, h)
    ys = np.arange(lo[1], hi[1] + 1e-9, h)
    zs = np.arange(lo[2], hi[2] + 1e-9, h)
    vol = np.empty((len(xs), len(ys), len(zs)), np.float32)
    for i in range(len(xs)):
        Y, Z = np.meshgrid(ys, zs, indexing="ij")
        P = np.stack([np.full_like(Y, xs[i]), Y, Z], axis=-1)
        vol[i] = fn(P)
    return vol, (xs, ys, zs)


def mesh_sdf(fn, lo, hi, h):
    from skimage.measure import marching_cubes
    vol, (xs, ys, zs) = grid_eval(fn, lo, hi, h)
    v, f, _, _ = marching_cubes(vol, level=0.0, spacing=(h, h, h))
    v = v + np.array(lo)
    # make winding agree with the outward direction (SDF increases outward)
    n = np.cross(v[f[:, 1]] - v[f[:, 0]], v[f[:, 2]] - v[f[:, 0]])
    c = v[f].mean(1)
    e = 0.01
    g = np.stack([fn(c + np.array(d) * e) - fn(c - np.array(d) * e)
                  for d in ((1, 0, 0), (0, 1, 0), (0, 0, 1))], axis=-1)
    if ((n * g).sum(1) > 0).mean() < 0.5:
        f = f[:, [0, 2, 1]]
    return v.astype(np.float32), f.astype(np.int32)


def sdf_normals(fn, v, e=0.004):
    g = np.stack([fn(v + np.array(d) * e) - fn(v - np.array(d) * e)
                  for d in ((1, 0, 0), (0, 1, 0), (0, 0, 1))], axis=-1)
    g /= np.maximum(np.linalg.norm(g, axis=1, keepdims=True), 1e-9)
    return g.astype(np.float32)


# ──────────────────────────────────────────────────────────────────────────────
#  base-skull fit: make cranium + jaw meet the face outline in position AND slope
# ──────────────────────────────────────────────────────────────────────────────

def sd_egg(p, cy, cz, Rx, Ry, Rzf, Rzb, cx=0.0):
    x = p[..., 0] - cx
    dy = p[..., 1] - cy
    dz = p[..., 2] - cz
    zs = np.where(dz > 0, Rzf, Rzb)
    q0, q1, q2 = x / Rx, dy / Ry, dz / zs
    k0 = np.sqrt(q0 * q0 + q1 * q1 + q2 * q2)
    k1 = np.sqrt((q0 / Rx) ** 2 + (q1 / Ry) ** 2 + (q2 / zs) ** 2)
    return np.where(k1 > 1e-9, k0 * (k0 - 1.0) / np.maximum(k1, 1e-9), -min(Rx, Ry))


def border_data():
    """Outline vertices of the canonical mask with outward normals."""
    V, F = load_canonical()
    seen = collections.Counter()
    for a, b, c in F:
        for e in ((a, b), (b, c), (c, a)):
            seen[(min(e), max(e))] += 1
    border = [e for e, n in seen.items() if n == 1]
    bset = sorted({v for e in border for v in e})
    fn = np.cross(V[F[:, 1]] - V[F[:, 0]], V[F[:, 2]] - V[F[:, 0]])
    vn = np.zeros_like(V)
    for k in range(3):
        np.add.at(vn, F[:, k], fn)
    vn /= np.maximum(np.linalg.norm(vn, axis=1, keepdims=True), 1e-9)
    return V[bset], vn[bset]


def base_sdf(p, th):
    cy, cz, Rx, Ry, Rzf, Rzb, cy2, cz2, Rx2, Ry2, Rz2 = th
    a = sd_egg(p, cy, cz, Rx, Ry, Rzf, Rzb)
    b = sd_egg(p, cy2, cz2, Rx2, Ry2, Rz2, Rz2)
    return smin(a, b, 0.20)


def fit_base(verbose=True):
    from scipy.optimize import least_squares
    P, N = border_data()
    th0 = np.array([0.20, -0.16, 0.70, 0.80, 0.57, 0.80, -0.52, -0.12, 0.60, 0.50, 0.50])
    lo = np.array([0.0, -0.4, 0.60, 0.6, 0.40, 0.60, -0.8, -0.4, 0.45, 0.35, 0.35])
    hi = np.array([0.4, 0.1, 0.78, 1.0, 0.80, 1.00, -0.3, 0.1, 0.75, 0.70, 0.70])

    def res(th):
        r = [base_sdf(P, th)]
        e = 0.004
        g = np.stack([base_sdf(P + np.array(d) * e, th) - base_sdf(P - np.array(d) * e, th)
                      for d in ((1, 0, 0), (0, 1, 0), (0, 0, 1))], axis=-1) / (2 * e)
        g /= np.maximum(np.linalg.norm(g, axis=1, keepdims=True), 1e-9)
        r.append(0.25 * (1.0 - (g * N).sum(1)))
        r.append([6.0 * (th[0] + th[3] - 1.0)])          # crown at y = +1
        r.append([1.5 * (th[1] - th[5] + 0.98)])         # back of skull at z ~ -0.98
        r.append([1.5 * (th[6] - th[9] + 1.02)])         # underside of the jaw ~ -1.02
        return np.concatenate([np.ravel(a) for a in r])

    sol = least_squares(res, th0, bounds=(lo, hi))
    if verbose:
        names = "cy cz Rx Ry Rzf Rzb cy2 cz2 Rx2 Ry2 Rz2".split()
        print("fit:", {n: round(float(v), 3) for n, v in zip(names, sol.x)})
        print("border |sdf| mean %.4f max %.4f" % (np.abs(base_sdf(P, sol.x)).mean(),
                                                  np.abs(base_sdf(P, sol.x)).max()))
    return sol.x


def band_mesh(fn, lo, hi, h, h_coarse=0.08, band=0.20, chunk=60000):
    """Marching cubes of fn, evaluating the expensive fn only near its zero set."""
    from skimage.measure import marching_cubes
    lo = np.asarray(lo, float)
    xs = np.arange(lo[0], hi[0] + 1e-9, h)
    ys = np.arange(lo[1], hi[1] + 1e-9, h)
    zs = np.arange(lo[2], hi[2] + 1e-9, h)
    cx = np.arange(lo[0], hi[0] + h_coarse, h_coarse)
    cy = np.arange(lo[1], hi[1] + h_coarse, h_coarse)
    cz = np.arange(lo[2], hi[2] + h_coarse, h_coarse)
    CP = np.stack(np.meshgrid(cx, cy, cz, indexing="ij"), axis=-1).reshape(-1, 3)
    fc = fn(CP).reshape(len(cx), len(cy), len(cz))
    near = np.abs(fc) < band
    near = ndi.binary_dilation(near, iterations=1)
    # fine voxel -> coarse cell
    ix = np.minimum((xs - lo[0]) // h_coarse, len(cx) - 1).astype(int)
    iy = np.minimum((ys - lo[1]) // h_coarse, len(cy) - 1).astype(int)
    iz = np.minimum((zs - lo[2]) // h_coarse, len(cz) - 1).astype(int)
    need = near[np.ix_(ix, iy, iz)]
    sign = np.sign(ndi.map_coordinates(
        fc, np.meshgrid((xs - lo[0]) / h_coarse, (ys - lo[1]) / h_coarse, (zs - lo[2]) / h_coarse,
                        indexing="ij"), order=1, mode="nearest"))
    vol = (sign * 0.5).astype(np.float32)
    idx = np.argwhere(need)
    for i in range(0, len(idx), chunk):
        b = idx[i:i + chunk]
        P = np.stack([xs[b[:, 0]], ys[b[:, 1]], zs[b[:, 2]]], axis=-1)
        vol[b[:, 0], b[:, 1], b[:, 2]] = fn(P)
    v, f, _, _ = marching_cubes(vol, level=0.0, spacing=(h, h, h))
    v = v + lo
    nrm = np.cross(v[f[:, 1]] - v[f[:, 0]], v[f[:, 2]] - v[f[:, 0]])
    c = v[f].mean(1)
    g = np.stack([fn(c + np.array(d) * 0.01) - fn(c - np.array(d) * 0.01)
                  for d in ((1, 0, 0), (0, 1, 0), (0, 0, 1))], axis=-1)
    if ((nrm * g).sum(1) > 0).mean() < 0.5:
        f = f[:, [0, 2, 1]]
    return v.astype(np.float32), f.astype(np.int32), int(need.sum())
