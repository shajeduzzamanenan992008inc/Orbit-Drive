"""Ear cups, ribbed neck, shoulders and chest as signed-distance primitives, plus the
union that joins them to the RBF head. Units: head half-heights, +y up, +z toward viewer."""
from __future__ import annotations
import numpy as np
from scipy import ndimage as ndi
from headsdf import smin, smax, sstep, sd_ellipsoid, sd_capsule

# measured off the reference render (1 unit = 153 px there)
CUP = dict(cx=0.755, cy=-0.095, cz=-0.20, a=0.305, b=0.255, hx=0.088, rr=0.050)
NECK_TOP, NECK_BASE = -0.95, -1.78


def _ell2d(u, v, a, b):
    q0, q1 = u / a, v / b
    k0 = np.sqrt(q0 * q0 + q1 * q1)
    k1 = np.sqrt((q0 / a) ** 2 + (q1 / b) ** 2)
    return np.where(k1 > 1e-9, k0 * (k0 - 1.0) / np.maximum(k1, 1e-9), -min(a, b))


def sd_cup(p):
    c = CUP
    x = np.abs(p[..., 0])
    a, b, rr = c["a"] - c["rr"], c["b"] - c["rr"], c["rr"]
    d2 = _ell2d(p[..., 1] - c["cy"], p[..., 2] - c["cz"], a, b)
    dx = np.abs(x - c["cx"]) - (c["hx"] - rr)
    d = np.minimum(np.maximum(d2, dx), 0.0) + np.hypot(np.maximum(d2, 0.0), np.maximum(dx, 0.0)) - rr
    dish2 = _ell2d(p[..., 1] - c["cy"], p[..., 2] - c["cz"], c["a"] * 0.74, c["b"] * 0.74)
    dish = np.maximum(dish2, -(x - (c["cx"] + c["hx"] - 0.026)))
    return smax(d, -dish, 0.012)


def sd_round_box(p, c, h, r):
    q = np.abs(p - np.asarray(c)) - (np.asarray(h) - r)
    return np.linalg.norm(np.maximum(q, 0.0), axis=-1) + np.minimum(np.max(q, axis=-1), 0.0) - r


def sd_ellipsoid_xz(x, z, y, cx, cz, rx, rz, y0, y1):
    """Vertical elliptic cylinder, capped."""
    dxz = np.sqrt(((x - cx) / rx) ** 2 + ((z - cz) / rz) ** 2) - 1.0
    d2 = dxz * np.minimum(rx, rz)
    dy = np.maximum(y0 - y, y - y1)
    return np.minimum(np.maximum(d2, dy), 0.0) + np.hypot(np.maximum(d2, 0.0), np.maximum(dy, 0.0))


def sd_neck(p):
    """Dark ribbed core + two tall silver plates (a short, thick mechanical neck)."""
    x, y, z = p[..., 0], p[..., 1], p[..., 2]
    t = np.clip((NECK_TOP - y) / (NECK_TOP - NECK_BASE), 0, 1)
    rx = 0.195 + 0.075 * t
    rz = 0.175 + 0.045 * t
    rib = 0.007 * np.sin((y - NECK_TOP) * (2 * np.pi / 0.105))
    core = sd_ellipsoid_xz(x, z, y, 0.0, -0.06, rx + rib, rz + rib, NECK_BASE, NECK_TOP + 0.3)
    plates = None
    ax = np.abs(x)
    q = np.stack([ax, y, z], axis=-1)
    plates = sd_round_box(q, (0.405, -1.12, -0.07), (0.075, 0.31, 0.150), 0.07)
    return core, plates


def sd_bust(p):
    x, y, z = p[..., 0], p[..., 1], p[..., 2]
    ax = np.abs(x)
    pq = np.stack([ax, y, z], axis=-1)
    chest = sd_ellipsoid(p, (0.0, -2.45, -0.40), (1.28, 1.10, 0.72))
    shoulder = sd_ellipsoid(pq, (1.10, -2.02, -0.30), (0.72, 0.52, 0.52))
    paul = sd_ellipsoid(pq, (1.45, -2.02, -0.25), (0.36, 0.50, 0.46))
    trap = sd_capsule(pq, (0.58, -1.42, -0.20), (1.12, -1.55, -0.26), 0.17, 0.20)
    d = smin(chest, shoulder, 0.22)
    d = smin(d, paul, 0.08)
    d = smin(d, trap, 0.14)
    # V notch where the neck enters the chest
    w = 0.30 + 0.34 * np.clip((y + 1.78) / 0.50, 0, 1)
    notch = np.maximum(ax - w, -(y + 1.80)) * 0.9
    notch = np.maximum(notch, np.abs(z + 0.04) - 0.26)
    d = smax(d, -notch, 0.07)
    joint = sd_capsule(pq, (1.16, -2.36, -0.12), (1.16, -1.74, -0.12), 0.085)
    return d, joint


def head_sdf_factory(rbf_grid):
    """Union of everything. Returns f(P) and a dict of component fields for material baking."""
    def comps(P):
        head = rbf_grid(P)
        cups = sd_cup(P)
        core, plates = sd_neck(P)
        bust, joint = sd_bust(P)
        return dict(head=head, cups=cups, core=core, plates=plates, bust=bust, joint=joint)

    def S(P):
        c = comps(P)
        d = smin(c["head"], c["cups"], 0.030)
        neck = smin(c["core"], c["plates"], 0.04)
        d = smin(d, neck, 0.10)
        d = smin(d, c["bust"], 0.08)
        d = smin(d, c["joint"], 0.03)
        return d
    return S, comps


class RbfGrid:
    """The RBF head sampled once on a grid (only near its surface) and read back with
    trilinear interpolation, so the union can be evaluated millions of times cheaply."""
    def __init__(self, rbf, lo, hi, h=0.02, band=0.30, h_coarse=0.08, chunk=60000):
        self.lo = np.asarray(lo, float); self.h = h
        xs = np.arange(lo[0], hi[0] + 1e-9, h); ys = np.arange(lo[1], hi[1] + 1e-9, h); zs = np.arange(lo[2], hi[2] + 1e-9, h)
        self.shape = (len(xs), len(ys), len(zs))
        cx = np.arange(lo[0], hi[0] + h_coarse, h_coarse); cy = np.arange(lo[1], hi[1] + h_coarse, h_coarse); cz = np.arange(lo[2], hi[2] + h_coarse, h_coarse)
        CP = np.stack(np.meshgrid(cx, cy, cz, indexing="ij"), axis=-1).reshape(-1, 3)
        fc = rbf(CP).reshape(len(cx), len(cy), len(cz))
        near = ndi.binary_dilation(np.abs(fc) < band, iterations=1)
        ix = np.minimum((xs - lo[0]) // h_coarse, len(cx) - 1).astype(int)
        iy = np.minimum((ys - lo[1]) // h_coarse, len(cy) - 1).astype(int)
        iz = np.minimum((zs - lo[2]) // h_coarse, len(cz) - 1).astype(int)
        need = near[np.ix_(ix, iy, iz)]
        g = np.meshgrid((xs - lo[0]) / h_coarse, (ys - lo[1]) / h_coarse, (zs - lo[2]) / h_coarse, indexing="ij")
        vol = np.clip(ndi.map_coordinates(fc, g, order=1, mode="nearest"), -0.6, 0.6).astype(np.float32)
        idx = np.argwhere(need)
        for i in range(0, len(idx), chunk):
            b = idx[i:i + chunk]
            P = np.stack([xs[b[:, 0]], ys[b[:, 1]], zs[b[:, 2]]], axis=-1)
            vol[b[:, 0], b[:, 1], b[:, 2]] = rbf(P)
        self.vol = vol

    def __call__(self, P):
        P = np.asarray(P)
        sh = P.shape[:-1]
        Q = P.reshape(-1, 3)
        out = np.full(len(Q), 0.6, np.float32)
        gx = (Q[:, 0] - self.lo[0]) / self.h; gy = (Q[:, 1] - self.lo[1]) / self.h; gz = (Q[:, 2] - self.lo[2]) / self.h
        inb = (gx >= 0) & (gy >= 0) & (gz >= 0) & (gx <= self.shape[0] - 1) & (gy <= self.shape[1] - 1) & (gz <= self.shape[2] - 1)
        if inb.any():
            if getattr(self, "_coef", None) is None:
                self._coef = ndi.spline_filter(self.vol.astype(np.float64), order=3)
            out[inb] = ndi.map_coordinates(self._coef, [gx[inb], gy[inb], gz[inb]], order=3,
                                           mode="nearest", prefilter=False)
        return out.reshape(sh)
