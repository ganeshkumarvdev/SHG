# Illustrated manual maintenance

Final staff deliverables live in `docs/user-manuals/illustrated/`: two DOCX files and their matching PDFs. Share the PDFs for reading/printing; edit the Word versions when needed. The Markdown guides remain supporting references.

`build_manuals.py` contains the reviewed plain-language procedures. It reads `.local/full-cycle-state.json` to select screenshots from an isolated acceptance run. Never point it at customer records. The login image is the public, empty sign-in screen. All other examples are synthetic UAT records; password inputs are masked and no recovery-token result is captured.

To refresh screenshots, use the existing isolated acceptance workflow with `SHG_MANUAL_SCREENSHOTS=1`. That opt-in saves filled forms before submission, plus screenshots with animations disabled. Run `frontend/tools/full-cycle-extra.mjs` afterward for the actual protected receipt viewer. Review permission/status/financial rules against current application source before rebuilding.

Build with a Python runtime providing `python-docx` and Pillow:

```powershell
py -3.13 ops/manuals/build_manuals.py
```

Render both DOCX files with the documents skill's `render_docx.py`, using `--emit_pdf` and output directories `.local/manual-qa/admin` and `.local/manual-qa/shared`. Native Word automation stalled on this workstation; the successful rendering used LibreOffice Writer, Poppler, Carlito/Noto fonts and pdf2image in an isolated Docker container. No host Word documents were changed. The local task image is `shg-manual-render:local`.

Run `verify_manuals.py` with PyMuPDF and Pillow. It checks task order, pagination, result paragraphs, text boundaries and PDF heading bookmarks, then copies matching rendered PDFs to the final directory. It also creates internal overview images for visual review. Review all pages and full-size examples after any layout change. Task counts in the verifier must be updated if procedures are added or removed.

The 7 December 2026 edition contains 32 Admin tasks across 35 pages and 22 shared tasks across 25 pages. All 21 existing full-cycle scenarios and five supplemental checks passed during screenshot capture. Layout checks passed; the cover, form screenshots, mobile Tamil screen and payment decisions were visually reviewed. PDFs contain selectable text and heading bookmarks.

The deployment remains staging. Documentation is not production acceptance: receipt scanning and off-server backup/restore readiness remain separate gates.
