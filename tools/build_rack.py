"""The bell rack's beams and posts as one model: previously over 200 runtime entities.
blender -b -P build_rack.py -- <lacquer.jpg> <out.glb>   Numbers mirror HallView.TIERS. Authored in the hall frame, glTF axes.
"""
import bpy, bmesh, math, sys
from mathutils import Matrix, Vector
a = sys.argv[sys.argv.index("--") + 1:]
bpy.ops.wm.read_factory_settings(use_empty=True)
sc = bpy.context.scene
TIERS = [(1.55, 45.0, .98), (1.35, 56.0, 1.47), (1.42, 45.0, 1.86)]
lac = bpy.data.materials.new("Lacquer"); lac.use_nodes = True
b = lac.node_tree.nodes["Principled BSDF"]; t = lac.node_tree.nodes.new("ShaderNodeTexImage"); t.image = bpy.data.images.load(a[0])
lac.node_tree.links.new(t.outputs[0], b.inputs["Base Color"]); b.inputs["Roughness"].default_value = .38
bro = bpy.data.materials.new("Bronze"); bro.use_nodes = True
b = bro.node_tree.nodes["Principled BSDF"]; b.inputs["Base Color"].default_value = (.32, .36, .24, 1); b.inputs["Metallic"].default_value = .8; b.inputs["Roughness"].default_value = .42
bm = bmesh.new(); uv = bm.loops.layers.uv.new("UV")
def box(center, yaw, size, mat, urep=1.0):
    """Long axis x. UV runs along it, so the painted bands follow the beam."""
    sx, sy, sz = size
    rot = Matrix.Rotation(yaw, 3, "Y")
    corners = [Vector((x * sx / 2, y * sy / 2, z * sz / 2)) for x in (-1, 1) for y in (-1, 1) for z in (-1, 1)]
    v = [bm.verts.new(Vector(center) + rot @ c) for c in corners]
    for f in ((0, 1, 3, 2), (4, 6, 7, 5), (0, 4, 5, 1), (2, 3, 7, 6), (0, 2, 6, 4), (1, 5, 7, 3)):
        face = bm.faces.new([v[i] for i in f]); face.material_index = mat
        for l, q in zip(face.loops, ((0, 0), (urep, 0), (urep, 1), (0, 1))): l[uv].uv = q
for ti, (r, spread, top) in enumerate(TIERS):
    steps = 14
    for k in range(steps):
        a0 = math.radians(-spread - 8 + (2 * spread + 16) * k / steps)
        a1 = math.radians(-spread - 8 + (2 * spread + 16) * (k + 1) / steps)
        mid = (a0 + a1) / 2
        ln = 2 * r * math.sin((a1 - a0) / 2) + .01
        c = (r * math.sin(mid), top + .04, -r * math.cos(mid))
        yaw = -mid
        box(c, yaw, (ln, .075, .075), 0, ln / .3)
        sx = c[0] + math.cos(yaw) * ln / 2; sz = c[2] - math.sin(yaw) * ln / 2
        box((sx, c[1], sz), yaw, (.05, .09, .09), 1)
    for side in (-1, 1):
        ang = math.radians(side * (spread + 8))
        x, z = r * math.sin(ang), -r * math.cos(ang)
        if ti > 0:
            below = TIERS[ti - 1][2]
            box((x, (top + below) / 2, z), 0, (.06, top - below, .06), 0, 1)
bm.normal_update(); bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
me = bpy.data.meshes.new("rack"); bm.to_mesh(me); bm.free()
o = bpy.data.objects.new("rack", me); sc.collection.objects.link(o); me.materials.append(lac); me.materials.append(bro)
o.matrix_world = Matrix(((1, 0, 0, 0), (0, 0, -1, 0), (0, 1, 0, 0), (0, 0, 0, 1)))
bpy.context.view_layer.objects.active = o; o.select_set(True); bpy.ops.object.transform_apply(location=True, rotation=True, scale=True)
bpy.ops.export_scene.gltf(filepath=a[1], use_selection=True, export_format="GLB", export_image_format="JPEG", export_jpeg_quality=88, export_tangents=False)
print("RACK-DONE", len(me.polygons))
