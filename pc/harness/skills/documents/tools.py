"""PDF, Word and Excel, in and out."""
import importlib
import os
import subprocess
import sys


def _need(module, package):
    try:
        return importlib.import_module(module)
    except ImportError:
        subprocess.run([sys.executable, "-m", "pip", "install", "--quiet", package], check=True, capture_output=True)
        importlib.invalidate_caches()
        return importlib.import_module(module)


def read_document(name):
    """הטקסט של PDF, Word או Excel."""
    kind = os.path.splitext(name)[1].lower()
    if kind == ".pdf":
        pages = _need("pypdf", "pypdf").PdfReader(name).pages
        return "\n".join(f"[page {i}]\n{p.extract_text()}" for i, p in enumerate(pages, 1))
    if kind == ".docx":
        document = _need("docx", "python-docx").Document(name)
        rows = [" | ".join(c.text for c in r.cells) for t in document.tables for r in t.rows]
        return "\n".join([p.text for p in document.paragraphs] + rows)
    if kind in (".xlsx", ".xlsm"):
        book = _need("openpyxl", "openpyxl").load_workbook(name, data_only=True)
        return "\n".join(f"[{s.title}]\n" + "\n".join("\t".join("" if v is None else str(v) for v in r) for r in s.iter_rows(values_only=True)) for s in book)
    raise ValueError("this reads pdf, docx and xlsx; for a text use load")


def save_table(name, rows):
    """שומר טבלת Excel. rows הוא רשימה של שורות, והראשונה היא הכותרות: save_table("out/list.xlsx", rows)."""
    openpyxl = _need("openpyxl", "openpyxl")
    book = openpyxl.Workbook()
    sheet = book.active
    for row in rows:
        sheet.append(list(row))
    for cell in sheet[1]:
        cell.font = openpyxl.styles.Font(bold=True)
    sheet.freeze_panes = "A2"
    book.save(name)
    return f"saved {name}, {len(rows) - 1} rows"


def save_document(name, text):
    """שומר מסמך Word. שורה שמתחילה ב-# היא כותרת: save_document("out/letter.docx", text)."""
    docx = _need("docx", "python-docx")
    document = docx.Document()
    for line in text.split("\n"):
        if line.startswith("#"):
            p = document.add_heading(line.lstrip("# "), level=min(3, len(line) - len(line.lstrip("#"))))
        elif line.strip():
            p = document.add_paragraph(line)
        else:
            continue
        if any("\u0590" <= c <= "\u05ff" for c in line):
            p.paragraph_format.element.get_or_add_pPr().append(docx.oxml.OxmlElement("w:bidi"))
    document.save(name)
    return "saved " + name
