"""Inspect rendered PDFs, copy final deliverables and create internal visual QA sheets."""
import json
import re
import shutil
from pathlib import Path
import pymupdf
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / 'docs/user-manuals/illustrated'
QA = ROOT / '.local/manual-qa'
records = []
for kind, stem, tasks in [('admin', 'NAMMASHG_ADMIN_MANUAL', 32), ('shared', 'NAMMASHG_ALL_USERS_MANUAL', 22)]:
    pdf = QA / kind / (stem + '.pdf')
    document = pymupdf.open(pdf)
    assert len(document) == tasks + 3, (stem, len(document))
    headings = []
    for n, page in enumerate(document):
        text = page.get_text()
        if n >= 3:
            match = re.search(r'\n(\d{2})\s+([^\n]+)', text)
            assert match, (stem, n + 1, 'missing task heading')
            headings.append(int(match.group(1)))
            assert 'Check the result' in text, (stem, n + 1, 'task overflow')
        for block in page.get_text('dict')['blocks']:
            if block['type'] == 0:
                x0, y0, x1, y1 = block['bbox']
                assert x0 >= 20 and x1 <= page.rect.width - 20 and y0 >= 10 and y1 <= page.rect.height - 10, (stem, n + 1, block['bbox'])
    assert headings == list(range(1, tasks + 1)), (stem, headings)
    assert len(document.get_toc()) >= tasks, 'Expected PDF navigation bookmarks'
    shutil.copyfile(pdf, OUT / pdf.name)
    pages = sorted((QA / kind).glob('page-*.png'), key=lambda p: int(p.stem.split('-')[-1]))
    # Eight pages per overview keeps every page large enough to spot layout defects.
    for start in range(0, len(pages), 8):
        chosen = pages[start:start+8]
        sheet = Image.new('RGB', (1120, 4 * 760), '#e8e8e8')
        draw = ImageDraw.Draw(sheet)
        for i, p in enumerate(chosen):
            im = Image.open(p).convert('RGB')
            im.thumbnail((550, 720))
            x, y = (i % 2) * 560, (i // 2) * 760
            sheet.paste(im, (x, y))
            draw.text((x + 12, y + 727), f'{kind} {p.stem}', fill='black')
        sheet.save(QA / f'{kind}-overview-{start//8+1}.png')
    records.append({'manual': stem, 'pages': len(document), 'tasks': tasks, 'bookmarks': len(document.get_toc()), 'checks': 'Sequential tasks; result on same page; no text beyond margins; selectable text; heading bookmarks'})
(OUT / 'validation.json').write_text(json.dumps(records, indent=2))
print(json.dumps(records, indent=2))
