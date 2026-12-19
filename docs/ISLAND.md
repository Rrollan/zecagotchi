# Pip’s island cast

<p>
<img src="screens/Mango3D.png" width="30%" alt="Mango, the crab on Shell Beach">
<img src="screens/Lumi3D.png" width="30%" alt="Lumi, the bat in Echo Cave">
<img src="screens/Puff3D.png" width="30%" alt="Puff, the bird at Beacon Hill">
</p>

**Play.** Tap a friend to see a reaction. Drag horizontally to turn the character. The first win at each island grants an egg. After hatching, walk across the bridge to the next island. From Beacon Hill, walk between the tree and the lighthouse to reach Coral Keys. Tap the planks or steer down from the clam to return. Continue up from Coral Keys for Moon Grove and Snowcap. Tap the counter on the map to choose a companion for Home.

**Runtime.** The Android app reads three local GLBs and the optimized island meshes from app/src/main/assets. There is no network request for art. Pip, the companions and the terrain share an OpenGL ES 3 context. Rive provides the gesture and reward overlays. Their source lives in art/tide. The Android build uses the bundled tide.riv.

**Models.** Each GLB contains the Idle and Cheer clips for standalone viewers. The game uses the same vertex data, colors and node pivots. FriendRig drives the eyes, wings, ears, claws, feet, crests and scarf from the local pose and game events. The packed attributes and joint names are specific to these models. Exporting arbitrary third-party GLBs into this folder is unsupported.

## Optional asset build

The checked-in assets are ready to play. To reproduce the character geometry and the ambient-occlusion layer from the repository root, use Python 3.11 with NumPy and SciPy plus Node.js.

```sh
python3 scripts/sculpt_friends.py
node scripts/light-friends.mjs
```

For the three island assets, keep the original high-resolution source files outside the APK. The project owner supplied the beach, cave and beacon GLBs. To rebuild the meshes with these originals, install cwebp and meshoptimizer 1.3.0 for Node, then run the following.

```sh
node scripts/pack-islands.mjs beach.glb cave.glb beacon.glb
```

The packer handles the input files' specific glTF layout and ground heights. After a mesh change check the landing pads and span endpoints in IslandRoute. The current scene has 65,998 terrain triangles across the three meshes before the shoreline pass.

## Render check

Run IslandStageTest on an Android device with GLES 3. The test checks the three poses, their rotated variants, the games and nine positions along the two local bridges and both directions of the crossing to Coral Keys. The optional instrumentation argument `-e portraits true` also writes transparent 1024 px PNGs to the test app's cache. These supply the smaller fallback images and the companion chooser.
