# NammaSHG brand assets

The supplied `SHG_sample_design.png` is preserved unchanged. Its cyan group and indigo supporting hands are traced into actual SVG paths. The grey background and border are removed. These assets contain no embedded raster images or external image references.

- `namma-shg-symbol.svg` and `namma-shg-symbol-dark.svg`: transparent traced artwork with original-style cyan and indigo colours.
- `namma-shg-wordmark.svg` and `namma-shg-wordmark-dark.svg`: traced artwork beside NammaSHG text; text colour changes for each surface.
- `namma-shg-app-icon.svg`: traced artwork on a white square with maskable padding.
- `preview.html` and `namma-shg-preview.png`: review board.
- `trace_logo.py`: reproducible standard-library PNG contour tracing with 0.7-pixel simplification tolerance. Run `python docs/branding/trace_logo.py` from the repository root to regenerate SVGs.

Artwork scales as vector geometry. Wordmark lettering uses system fonts. Platform PNG exports, manifest and maskable-icon acceptance remain part of PWA implementation. No Angular screens are implemented yet.
