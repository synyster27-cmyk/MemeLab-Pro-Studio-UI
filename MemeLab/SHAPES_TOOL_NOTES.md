# Shapes tool upgrade

- Added a Shapes toolbar button beside Crop.
- Added a dark, scrollable shape picker with 20 presets: Line, Arrow, Square, Rounded, Circle, Triangle, Diamond, Star, Pentagon, Hexagon, Burst, Lightning, Heart, Flower, Cloud, Speech, Chevron, Ring, Cross, Plus.
- Shape dialog includes Scale, Opacity, Fill/Stroke mode, curated color swatches, and HEX entry.
- Applying a shape adds it as a transparent image layer; it can be selected, moved, rotated, and resized using the existing image-layer transform gestures and layer controls. Undo restores the previous state.
- Shapes are rasterized when added, so their individual geometry is not editable after insertion (but the image-layer transform remains editable).
- Android Gradle build/device test not run in this environment.
