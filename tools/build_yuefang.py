"""编钟乐坊 0.7.0 (PICO 1130: 「编钟好看，场景还能提升」): the hall as a real room in place of the panorama on a
sphere — a Chu music hall after the lacquerware and the tomb of Marquis Yi of Zeng: plastered walls with a black-and-red
lacquer dado and frieze, red lacquer columns on black feet carrying bracket blocks and black beams, a boarded ceiling,
lattice windows high in both side walls, a five-leaf lacquer screen behind the bells with hangings either side, a rush
mat on the planks, low lacquer tables with vessels, and six bronze lamp stands whose light is baked in with the windows'.
(The room builder is BilliardsHall/tools/build_hall.py's: walls, woodwork and furniture as one mesh, baked to one atlas.)

blender -b -P tools/build_yuefang.py -- <tex dir> <shared tex dir> <out dir> <atlas px> <samples>
Writes shell_yuefang.glb (mesh with atlas UVs) and shell_yuefang.jpg. The game draws it unlit (render.HallView).
"""
import bpy, bmesh, math, os, sys
from mathutils import Matrix, Vector
a = sys.argv[sys.argv.index("--") + 1:]
LAB, OLD, OUT, PX, SPP = a[0], a[1], a[2], int(a[3]), int(a[4])
ONLY = set()
os.makedirs(OUT, exist_ok=True)

def material(name, path=None, color=(.3, .2, .12), rough=.8, emit=0.0, tint=None):
    m = bpy.data.materials.new(name); m.use_nodes = True
    b = m.node_tree.nodes["Principled BSDF"]
    b.inputs["Base Color"].default_value = (*color, 1); b.inputs["Roughness"].default_value = rough
    if path:
        t = m.node_tree.nodes.new("ShaderNodeTexImage"); t.image = bpy.data.images.load(path)
        if tint:
            mx = m.node_tree.nodes.new("ShaderNodeMix"); mx.data_type = "RGBA"; mx.blend_type = "MULTIPLY"; mx.inputs[0].default_value = 1.0
            m.node_tree.links.new(t.outputs[0], mx.inputs[6]); mx.inputs[7].default_value = (*tint, 1)
            m.node_tree.links.new(mx.outputs[2], b.inputs["Base Color"])
        else:
            m.node_tree.links.new(t.outputs[0], b.inputs["Base Color"])
    if emit:
        b.inputs["Emission Color"].default_value = (*color, 1); b.inputs["Emission Strength"].default_value = emit
    return m

class Room:
    """Authored in glTF axes (y up, player at the origin facing -z), then rotated to Blender's."""
    def __init__(self, name):
        bpy.ops.wm.read_factory_settings(use_empty=True)
        self.name = name; self.sc = bpy.context.scene; self.bm = bmesh.new(); self.uv = self.bm.loops.layers.uv.new("UV"); self.mats = []
    def mat(self, m):
        if m not in self.mats: self.mats.append(m)
        return self.mats.index(m)
    def quad(self, p, u, v, m, tile=(1, 1)):
        """Corner p, edges u and v; normal is u x v. tile: metres per texture repeat."""
        p, u, v = Vector(p), Vector(u), Vector(v)
        f = self.bm.faces.new([self.bm.verts.new(c) for c in (p, p + u, p + u + v, p + v)])
        f.material_index = self.mat(m)
        lu, lv = u.length / tile[0], v.length / tile[1]
        for l, q in zip(f.loops, ((0, 0), (lu, 0), (lu, lv), (0, lv))): l[self.uv].uv = q
    def box(self, lo, hi, m, tile=(1, 1)):
        x0, y0, z0 = lo; x1, y1, z1 = hi
        dx, dy, dz = x1 - x0, y1 - y0, z1 - z0
        self.quad((x0, y0, z1), (dx, 0, 0), (0, dy, 0), m, tile)
        self.quad((x1, y0, z0), (-dx, 0, 0), (0, dy, 0), m, tile)
        self.quad((x0, y1, z1), (dx, 0, 0), (0, 0, -dz), m, tile)
        self.quad((x0, y0, z0), (dx, 0, 0), (0, 0, dz), m, tile)
        self.quad((x0, y0, z0), (0, 0, dz), (0, dy, 0), m, tile)
        self.quad((x1, y0, z1), (0, 0, -dz), (0, dy, 0), m, tile)
    def shell(self, half, h, wall, floor, ceil, wall_tile=(2, 2), floor_tile=(1.5, 1.5)):
        s = half
        self.quad((-s, 0, s), (2 * s, 0, 0), (0, 0, -2 * s), floor, floor_tile)
        self.quad((-s, h, -s), (2 * s, 0, 0), (0, 0, 2 * s), ceil, (2, 2))
        self.quad((-s, 0, -s), (2 * s, 0, 0), (0, h, 0), wall, wall_tile)
        self.quad((s, 0, s), (-2 * s, 0, 0), (0, h, 0), wall, wall_tile)
        self.quad((-s, 0, s), (0, 0, -2 * s), (0, h, 0), wall, wall_tile)
        self.quad((s, 0, -s), (0, 0, 2 * s), (0, h, 0), wall, wall_tile)
    def trim(self, half, y0, y1, depth, m, tile=(1.5, 1.5)):
        s = half
        self.box((-s, y0, -s), (s, y1, -s + depth), m, tile); self.box((-s, y0, s - depth), (s, y1, s), m, tile)
        self.box((-s, y0, -s), (-s + depth, y1, s), m, tile); self.box((s - depth, y0, -s), (s, y1, s), m, tile)
    def lamp(self, at, color, watt, size=.3):
        d = bpy.data.lights.new("l", "POINT"); d.color = color; d.energy = watt * 1.5; d.shadow_soft_size = size
        o = bpy.data.objects.new("l", d); o.location = (at[0], -at[2], at[1]); self.sc.collection.objects.link(o)
    def finish(self):
        sc = self.sc; sc.render.engine = "CYCLES"; sc.cycles.device = "CPU"; sc.cycles.samples = SPP; sc.cycles.use_denoising = False
        w = bpy.data.worlds.new("w"); sc.world = w; w.use_nodes = True
        w.node_tree.nodes["Background"].inputs[0].default_value = (.5, .5, .55, 1); w.node_tree.nodes["Background"].inputs[1].default_value = .1
        me = bpy.data.meshes.new(self.name); self.bm.to_mesh(me); self.bm.free()
        for m in self.mats: me.materials.append(m)
        o = bpy.data.objects.new(self.name, me); sc.collection.objects.link(o)
        o.matrix_world = Matrix(((1, 0, 0, 0), (0, 0, -1, 0), (0, 1, 0, 0), (0, 0, 0, 1)))
        bpy.context.view_layer.objects.active = o; o.select_set(True); bpy.ops.object.transform_apply(location=True, rotation=True, scale=True)
        atlas = me.uv_layers.new(name="Atlas"); me.uv_layers.active = atlas
        bpy.ops.object.mode_set(mode="EDIT"); bpy.ops.mesh.select_all(action="SELECT")
        bpy.ops.uv.smart_project(angle_limit=math.radians(50), island_margin=.006, area_weight=.5)
        bpy.ops.object.mode_set(mode="OBJECT")
        img = bpy.data.images.new("atlas", PX, PX, float_buffer=True, alpha=False)
        for m in me.materials:
            n = m.node_tree.nodes.new("ShaderNodeTexImage"); n.image = img; m.node_tree.nodes.active = n
            for node in m.node_tree.nodes:
                if node.type == "TEX_IMAGE" and node is not n:
                    uvn = m.node_tree.nodes.new("ShaderNodeUVMap"); uvn.uv_map = "UV"; m.node_tree.links.new(uvn.outputs[0], node.inputs[0])
        me.uv_layers.active = atlas
        sc.render.bake.margin = 8; sc.render.bake.target = "IMAGE_TEXTURES"
        bpy.ops.object.bake(type="COMBINED", pass_filter={"DIRECT", "INDIRECT", "DIFFUSE", "EMIT"}, use_clear=True)
        sc.view_settings.view_transform = "Standard"; sc.view_settings.look = "None"
        sc.use_nodes = True; ct = sc.node_tree; ct.nodes.clear()
        ni = ct.nodes.new("CompositorNodeImage"); ni.image = img
        nd = ct.nodes.new("CompositorNodeDenoise"); nd.use_hdr = True; nd.prefilter = "NONE"
        nc = ct.nodes.new("CompositorNodeComposite")
        ct.links.new(ni.outputs[0], nd.inputs[0]); ct.links.new(nd.outputs[0], nc.inputs[0])
        sc.render.resolution_x = PX; sc.render.resolution_y = PX; sc.render.resolution_percentage = 100
        sc.render.filepath = f"{OUT}/shell_{self.name}.jpg"; sc.render.image_settings.file_format = "JPEG"; sc.render.image_settings.quality = 88
        sc.render.use_compositing = True; bpy.ops.render.render(write_still=True); sc.use_nodes = False
        for i in range(len(me.uv_layers) - 1, -1, -1):
            if me.uv_layers[i].name != "Atlas": me.uv_layers.remove(me.uv_layers[i])
        me.materials.clear(); pm = bpy.data.materials.new("Shell"); me.materials.append(pm)
        bpy.ops.object.select_all(action="DESELECT"); o.select_set(True)
        bpy.ops.export_scene.gltf(filepath=f"{OUT}/shell_{self.name}.glb", use_selection=True, export_format="GLB", export_tangents=False, export_normals=False)
        print("SHELL-DONE", self.name, len(me.polygons), flush=True)


def T(n): return f"{LAB}/{n}.jpg"
def B(n): return f"{OLD}/{n}"

def lit(name, path, strength):
    m = bpy.data.materials.new(name); m.use_nodes = True
    nt = m.node_tree; b = nt.nodes["Principled BSDF"]
    t = nt.nodes.new("ShaderNodeTexImage"); t.image = bpy.data.images.load(path)
    nt.links.new(t.outputs[0], b.inputs["Base Color"]); nt.links.new(t.outputs[0], b.inputs["Emission Color"])
    b.inputs["Emission Strength"].default_value = strength
    return m

r = Room("yuefang")
m = dict(
    plaster=material("plaster", T("plaster")), red=material("red", T("lacquer_red"), rough=.35), black=material("black", T("lacquer_black"), rough=.3),
    band=material("band", B("lacquer.jpeg"), rough=.3), mat=material("mat", T("mat")), planks=material("planks", B("planks.jpeg"), tint=(.34, .24, .18)),
    boards=material("boards", B("planks.jpeg"), tint=(.2, .13, .1)), hanging=material("hanging", T("hanging"), rough=.9), lattice=lit("lattice", T("lattice"), 3.2),
    bronze=material("bronze", None, (.32, .26, .14), .45), flame=material("flame", None, (1, .72, .36), 1, 9.0), gold=material("gold", None, (.72, .55, .2), .4),
    jade=material("jade", None, (.3, .42, .34), .35),
)
S = 5.5; H = 5.0
r.shell(S, H, m["plaster"], m["planks"], m["boards"], (2.2, 2.2), (2.6, 2.6))
# The dado and the frieze: black lacquer with the red cloud band; thin gold rails.
r.trim(S, 0, 1.3, .03, m["band"], (2.6, 1.3)); r.trim(S, 1.3, 1.36, .05, m["gold"]); r.trim(S, 0, .12, .05, m["black"])
r.trim(S, H - 1.15, H - .45, .04, m["band"], (1.4, .7)); r.trim(S, H - .45, H, .08, m["black"]); r.trim(S, H - 1.2, H - 1.15, .055, m["gold"])
# The rush mat on the planks, with a black border, under the bells and the players.
r.box((-3.9, 0, -3.9), (3.9, .012, 3.9), m["black"]); r.box((-3.75, .012, -3.75), (3.75, .02, 3.75), m["mat"], (1.2, 1.2))
# Columns: red lacquer on a black foot, a bracket block (斗拱, stepped out) under the beams.
def column(x, z):
    w = .17
    r.box((x - w - .05, 0, z - w - .05), (x + w + .05, .22, z + w + .05), m["black"])
    r.box((x - w, .22, z - w), (x + w, H - 1.0, z + w), m["red"], (.8, 2.4))
    r.box((x - w - .02, 1.5, z - w - .02), (x + w + .02, 1.58, z + w + .02), m["gold"])
    for k, (e, y0, y1) in enumerate(((.06, H - 1.0, H - .86), (.16, H - .86, H - .72), (.28, H - .72, H - .58))):
        r.box((x - w - e, y0, z - w - e), (x + w + e, y1, z + w + e), m["black"] if k % 2 == 0 else m["red"])
cols = [(x, z) for x in (-4.6, -1.55, 1.55, 4.6) for z in (-4.6, 4.6)] + [(x, z) for x in (-4.6, 4.6) for z in (-1.55, 1.55)]
for x, z in cols: column(x, z)
# Beams on the brackets: a ring along the walls and four across the hall; a boarded ceiling over rafters.
for z in (-4.6, 4.6): r.box((-S, H - .58, z - .16), (S, H - .2, z + .16), m["black"], (2.0, .4))
for x in (-4.6, 4.6): r.box((x - .16, H - .58, -S), (x + .16, H - .2, S), m["black"], (2.0, .4))
for x in (-1.55, 1.55): r.box((x - .14, H - .56, -S), (x + .14, H - .22, S), m["black"], (2.0, .4))
for z in (-1.55, 1.55): r.box((-S, H - .52, z - .12), (S, H - .24, z + .12), m["red"], (2.0, .4))
for k in range(-8, 9): r.box((k * .62 - .04, H - .2, -S), (k * .62 + .04, H - .06, S), m["red"], (2.0, .4))
# Lattice windows high in both side walls, three a side, lit from outside; daylight falls in from them.
for sx in (-1, 1):
    for z in (-3.1, 0.0, 3.1):
        x = sx * (S - .012)
        r.box((min(x, x + sx * .01), 2.55, z - .95), (max(x, x + sx * .01), 3.7, z + .95), m["lattice"], (.95, .575))
        for zz in (z - 1.03, z + .95): r.box((min(x - sx * .07, x), 2.47, zz), (max(x - sx * .07, x), 3.78, zz + .08), m["black"])
        for yy in (2.47, 3.7): r.box((min(x - sx * .07, x), yy, z - 1.03), (max(x - sx * .07, x), yy + .08, z + 1.03), m["black"])
        r.lamp((sx * (S - 1.0), 3.1, z), (1, .93, .8), 60, 1.0)
# Behind the bells: a lacquer screen of five leaves in gold frames, hangings either side of it.
for k in range(-2, 3):
    x = k * 1.16
    r.box((x - .56, .16, -S + .12), (x + .56, 2.9, -S + .17), m["band"], (1.12, 2.74))
    r.box((x - .58, .1, -S + .1), (x + .58, .16, -S + .19), m["gold"]); r.box((x - .58, 2.9, -S + .1), (x + .58, 2.97, -S + .19), m["gold"])
    for xx in (x - .58, x + .545): r.box((xx, .1, -S + .1), (xx + .035, 2.97, -S + .19), m["gold"])
for sx in (-1, 1):
    r.box((sx * 3.25 - .55, .5, -S + .1), (sx * 3.25 + .55, 3.75, -S + .16), m["hanging"], (1.1, 3.25))
    r.box((sx * 3.25 - .62, 3.75, -S + .08), (sx * 3.25 + .62, 3.83, -S + .2), m["black"])
# Hangings between the columns of the side walls and by the door behind.
for sx in (-1, 1):
    for z in (-3.1, 3.1):
        x = sx * (S - .1)
        r.box((min(x, x - sx * .05), .45, z - .8), (max(x, x - sx * .05), 2.35, z + .8), m["hanging"], (1.6, 1.9))
for x in (-3.1, 3.1): r.box((x - .8, .45, S - .16), (x + .8, 3.3, S - .1), m["hanging"], (1.6, 2.85))
# The door behind the player: black lacquer leaves in a red frame.
r.box((-1.1, 0, S - .06), (1.1, 2.7, S - .02), m["black"], (1.1, 2.7)); r.box((-1.25, 0, S - .1), (-1.1, 2.9, S - .01), m["red"]); r.box((1.1, 0, S - .1), (1.25, 2.9, S - .01), m["red"])
r.box((-1.25, 2.7, S - .1), (1.25, 2.9, S - .01), m["red"])
# Low lacquer tables along the sides with bronze and jade vessels.
for sx in (-1, 1):
    for z in (-1.0, 1.9):
        x = sx * 4.05
        r.box((x - .3, .34, z - .7), (x + .3, .4, z + .7), m["black"]); r.box((x - .32, .4, z - .72), (x + .32, .415, z + .72), m["red"])
        for zz in (z - .62, z + .56): r.box((x - .26, 0, zz), (x + .26, .34, zz + .06), m["black"])
        r.box((x - .09, .415, z - .45), (x + .09, .62, z - .27), m["bronze"]); r.box((x - .07, .415, z + .1), (x + .07, .56, z + .24), m["jade"])
        r.box((x - .12, .415, z + .38), (x + .12, .47, z + .62), m["bronze"])
# Bronze lamp stands (连枝灯): a stem on a round foot, three tiers of cups with flames; their light is baked in.
def lamp_stand(x, z, watts):
    r.box((x - .13, 0, z - .13), (x + .13, .05, z + .13), m["bronze"]); r.box((x - .022, .05, z - .022), (x + .022, 1.62, z + .022), m["bronze"])
    for k, y in enumerate((.95, 1.28, 1.6)):
        arm = .28 - .07 * k
        r.box((x - arm, y, z - .012), (x + arm, y + .02, z + .012), m["bronze"]); r.box((x - .012, y, z - arm), (x + .012, y + .02, z + arm), m["bronze"])
        for dx, dz in ((arm, 0), (-arm, 0), (0, arm), (0, -arm)):
            r.box((x + dx - .035, y + .02, z + dz - .035), (x + dx + .035, y + .05, z + dz + .035), m["bronze"])
            r.box((x + dx - .014, y + .05, z + dz - .014), (x + dx + .014, y + .095, z + dz + .014), m["flame"])
    r.lamp((x, 1.75, z), (1, .74, .42), watts, .25)
for x, z, w in ((-2.75, -2.6, 42), (2.75, -2.6, 42), (-3.2, .5, 34), (3.2, .5, 34), (-2.4, 3.3, 26), (2.4, 3.3, 26)): lamp_stand(x, z, w)
# A soft fill over the bells and the middle, so the bronze reads (PICO 1120: the hall was dark).
for at, w in (((0, 3.9, -1.6), 60), ((-2.2, 3.9, .6), 34), ((2.2, 3.9, .6), 34), ((0, 3.9, 2.8), 30)): r.lamp(at, (1, .9, .75), w, 1.2)
r.finish()
print("YUEFANG-DONE", flush=True)
