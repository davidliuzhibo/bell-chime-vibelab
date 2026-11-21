"""Builds the chime bell (甬钟) the way the Marquis Yi of Zeng's bells are shaped, 1 m tall.

blender -b --factory-startup --python tools/make_bell.py -- <out.glb> [preview.png [skin.jpg]]

The body's cross-section is a lens (two arcs meeting at sharp edges, the 合瓦 shape), wider at the
mouth than at the top; the mouth's front and back edges arch upward (于). On each face, two panels
of nine bosses (枚) flank the plain middle band (钲); a ridge frames them. On top, the shank (甬)
with its ring (旋). Bronze with green patina, as vertex colors over a metallic material, the bosses
and ridges rubbed bright. Stands on its mouth's corners at 0, the shank's top at 1 m; faces +z
(glTF) toward the player.
"""
import math
import sys

import bmesh
import bpy
from mathutils import Vector, noise

args = sys.argv[sys.argv.index("--") + 1:]
out = args[0]
preview = args[1] if len(args) > 1 else None
skin = args[2] if len(args) > 2 else None

bpy.ops.wm.read_factory_settings(use_empty=True)

BODY_H = 0.66
SEGS = 96
ROWS = 40


def lens(a, b, t):
    """A point on the lens outline: t in [0, 1) goes front arc left->right then back arc right->left.
    a: half-width (x), b: half-depth (y, Blender's front is -y)."""
    # Each arc spans x in [-a, a] with y = -/+ b * (1 - (x/a)^2) ** 0.75 (fuller than a parabola).
    if t < 0.5:
        x = -a + 4 * a * t
        y = -b * max(0.0, 1 - (x / a) ** 2) ** 0.4
    else:
        x = a - 4 * a * (t - 0.5)
        y = b * max(0.0, 1 - (x / a) ** 2) ** 0.4
    return x, y


def body_mesh():
    bm = bmesh.new()
    rings = []
    for r in range(ROWS + 1):
        v = r / ROWS
        a = 0.39 - 0.1 * v
        b = 0.25 - 0.07 * v
        ring = []
        for s in range(SEGS):
            t = s / SEGS
            x, y = lens(a, b, t)
            # The mouth arches up in the middle of each face (zero at the sharp edges).
            arch = 0.11 * max(0.0, 1 - (x / a) ** 2)
            z = arch * (1 - v) + v * BODY_H
            ring.append(bm.verts.new((x, y, z)))
        rings.append(ring)
    for r in range(ROWS):
        for s in range(SEGS):
            a, b = rings[r][s], rings[r][(s + 1) % SEGS]
            c, d = rings[r + 1][(s + 1) % SEGS], rings[r + 1][s]
            bm.faces.new((a, b, c, d))
    # The top (舞): a cap.
    cap = bm.faces.new(rings[-1])
    # Around the body, u follows the arc length (by x alone the texture crowds into streaks where
    # the lens turns sharply at the side edges); the cap is projected flat.
    where = {}
    for r, ring in enumerate(rings):
        d = [0.0]
        for k in range(SEGS):
            d.append(d[-1] + (ring[(k + 1) % SEGS].co - ring[k].co).length)
        for k, vert in enumerate(ring):
            where[vert] = (k, d[k] / d[-1])
    uv = bm.loops.layers.uv.new("UVMap")
    for f in bm.faces:
        ks = [where[lp.vert][0] for lp in f.loops]
        wraps = max(ks) - min(ks) > SEGS // 2
        for lp in f.loops:
            co = lp.vert.co
            if f is cap:
                lp[uv].uv = (0.5 + co.x * 0.6, 0.5 + co.y * 0.6)
                continue
            k, u = where[lp.vert]
            if wraps and k == 0:
                u = 1.0
            lp[uv].uv = (u, co.z / BODY_H)
    me = bpy.data.meshes.new("body")
    bm.to_mesh(me)
    bm.free()
    ob = bpy.data.objects.new("body", me)
    bpy.context.scene.collection.objects.link(ob)
    sol = ob.modifiers.new("solid", "SOLIDIFY")
    sol.thickness = 0.018
    sol.offset = -1
    bpy.context.view_layer.objects.active = ob
    ob.select_set(True)
    bpy.ops.object.modifier_apply(modifier="solid")
    ob.select_set(False)
    return ob


def face_point(side, u, v):
    """A point on a face's surface and its outward normal: side -1 front (-y), +1 back; u in -1..1
    across, v in 0..1 up the body."""
    a = 0.39 - 0.1 * v
    b = 0.25 - 0.07 * v
    x = u * a
    y = side * b * max(0.0, 1 - u * u) ** 0.4
    arch = 0.11 * max(0.0, 1 - u * u)
    z = arch * (1 - v) + v * BODY_H
    # The face is y = side * F(x); its outward normal is (-F'(x), side, 0) (tilted a little up).
    fp = b * 0.4 * max(1e-6, 1 - u * u) ** -0.6 * (-2 * u / a) if abs(u) < 0.999 else 0.0
    n = Vector((-fp, side, 0.12)).normalized()
    return Vector((x, y, z)), n


def boss(at, normal, r=0.022, h=0.05):
    bpy.ops.mesh.primitive_cone_add(vertices=12, radius1=r, radius2=r * 0.55, depth=h)
    ob = bpy.context.active_object
    ob.location = at + normal * (h * 0.45)
    ob.rotation_mode = "QUATERNION"
    ob.rotation_quaternion = Vector((0, 0, 1)).rotation_difference(normal)
    bpy.ops.mesh.primitive_uv_sphere_add(segments=10, ring_count=6, radius=r * 0.62)
    cap = bpy.context.active_object
    cap.location = at + normal * (h * 0.95)
    return [ob, cap]


def ridge(points, normal_side):
    """A thin raised frame line along [points] on a face (small boxes end to end)."""
    obs = []
    for p0, p1 in zip(points, points[1:]):
        mid = (p0 + p1) / 2
        d = p1 - p0
        bpy.ops.mesh.primitive_cube_add(size=1)
        ob = bpy.context.active_object
        ob.location = mid + Vector((0, normal_side * 0.008, 0))
        ob.scale = (max(d.length, 0.004) / 2 + 0.002, 0.006, 0.006)
        ob.rotation_euler = (0, -math.atan2(d.z, d.x), 0)
        obs.append(ob)
    return obs


body = body_mesh()
parts = [body]
bright = []
for side in (-1, 1):
    for panel in (-1, 1):
        for row in range(3):
            for col in range(3):
                u = panel * (0.3 + col * 0.18)
                v = 0.45 + row * 0.16
                p, n = face_point(side, u, v)
                bright += boss(p, n)
    # The frame lines of the panels and the middle band.
    for u0 in (-0.86, -0.22, 0.22, 0.86):
        pts = [face_point(side, u0, 0.36 + 0.57 * k / 12)[0] for k in range(13)]
        bright += ridge(pts, side)
    for v0 in (0.36, 0.93):
        pts = [face_point(side, -0.86 + 1.72 * k / 16, v0)[0] for k in range(17)]
        bright += ridge(pts, side)

# The shank (甬) and its ring (旋).
bpy.ops.mesh.primitive_cone_add(vertices=24, radius1=0.055, radius2=0.04, depth=0.34)
shank = bpy.context.active_object
shank.location = (0, 0, BODY_H + 0.17)
bpy.ops.mesh.primitive_torus_add(major_radius=0.058, minor_radius=0.014)
ring = bpy.context.active_object
ring.location = (0, 0, BODY_H + 0.12)
bpy.ops.mesh.primitive_cylinder_add(vertices=24, radius=0.045, depth=0.02)
top = bpy.context.active_object
top.location = (0, 0, BODY_H + 0.335)
parts += [shank, top]
bright += [ring]

# One mesh; vertex colors: patina over bronze, the raised parts rubbed bright.
for o in bpy.context.scene.objects:
    o.select_set(o.type == "MESH")
bpy.context.view_layer.objects.active = body
bright_names = {o.name for o in bright}
for o in bpy.context.scene.objects:
    if o.type == "MESH":
        o.data.attributes.new("tag", "FLOAT", "POINT")
        for d in o.data.attributes["tag"].data:
            d.value = 1.0 if o.name in bright_names else 0.0
bpy.ops.object.join()
ob = bpy.context.active_object
ob.name = "bell"
me = ob.data
col = me.color_attributes.new("Col", "FLOAT_COLOR", "POINT")
tag = me.attributes["tag"].data
for i, v in enumerate(me.vertices):
    p = v.co
    n1 = noise.noise(p * 9.0) * 0.5 + 0.5
    n2 = noise.noise(p * 31.0 + Vector((3, 1, 2))) * 0.5 + 0.5
    patina = min(1.0, max(0.0, 0.25 + 0.9 * n1 - 0.25 * n2))
    green = Vector((0.07, 0.22, 0.16))
    teal = Vector((0.16, 0.4, 0.33))
    bronze = Vector((0.3, 0.19, 0.08))
    n3 = noise.noise(p * 70.0) * 0.5 + 0.5
    c = green.lerp(teal, n2 ** 2).lerp(bronze, (1 - patina) ** 2 * 0.85) * (0.75 + 0.5 * n3)
    if tag[i].value > 0.5:
        c = c.lerp(Vector((0.78, 0.58, 0.26)), 0.7)
    col.data[i].color = (c.x, c.y, c.z, 1.0)
me.attributes.remove(me.attributes["tag"])
for p in me.polygons:
    p.use_smooth = True

mat = bpy.data.materials.new("bronze")
mat.use_nodes = True
nt = mat.node_tree
bsdf = nt.nodes["Principled BSDF"]
vc = nt.nodes.new("ShaderNodeVertexColor")
vc.layer_name = "Col"
if skin:
    img = nt.nodes.new("ShaderNodeTexImage")
    img.image = bpy.data.images.load(skin)
    mul = nt.nodes.new("ShaderNodeMix")
    mul.data_type = "RGBA"
    mul.blend_type = "MULTIPLY"
    mul.inputs["Factor"].default_value = 0.85
    nt.links.new(vc.outputs["Color"], mul.inputs[6])
    nt.links.new(img.outputs["Color"], mul.inputs[7])
    nt.links.new(mul.outputs[2], bsdf.inputs["Base Color"])
else:
    nt.links.new(vc.outputs["Color"], bsdf.inputs["Base Color"])
bsdf.inputs["Metallic"].default_value = 0.65
bsdf.inputs["Roughness"].default_value = 0.42
me.materials.append(mat)

# Normalize: 1 m tall, mouth corners on 0, centered.
bpy.ops.object.transform_apply(location=True, rotation=True, scale=True)
zs = [v.co.z for v in me.vertices]
lo, hi = min(zs), max(zs)
s = 1.0 / (hi - lo)
for v in me.vertices:
    v.co.z -= lo
    v.co *= s
tris = sum(len(p.vertices) - 2 for p in me.polygons)
bpy.ops.export_scene.gltf(filepath=out, export_format="GLB", export_yup=True, export_vertex_color="ACTIVE", export_all_vertex_colors=False)
print(f"bell: {tris} tris -> {out}")

if preview:
    cam = bpy.data.objects.new("cam", bpy.data.cameras.new("cam"))
    bpy.context.scene.collection.objects.link(cam)
    cam.location = (0.9, -2.4, 0.75)
    cam.rotation_euler = (math.radians(86), 0, math.radians(20))
    bpy.context.scene.camera = cam
    light = bpy.data.objects.new("sun", bpy.data.lights.new("sun", "SUN"))
    light.data.energy = 4
    light.rotation_euler = (math.radians(50), 0, math.radians(30))
    bpy.context.scene.collection.objects.link(light)
    w = bpy.data.worlds.new("w")
    bpy.context.scene.world = w
    w.use_nodes = True
    w.node_tree.nodes["Background"].inputs["Color"].default_value = (0.75, 0.75, 0.75, 1)
    sc = bpy.context.scene
    sc.render.engine = "BLENDER_EEVEE_NEXT"
    sc.render.resolution_x = sc.render.resolution_y = 420
    sc.render.filepath = preview
    bpy.ops.render.render(write_still=True)
