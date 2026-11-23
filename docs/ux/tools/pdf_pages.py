"""Read the page number of every named destination in a PDF printed by Chrome.

Usage: python3 pdf_pages.py IN.pdf OUT.json
Chrome writes one named destination per link target (/Dests in the catalog). The table of contents links to
every heading, so this gives the page of each heading. Standard library only.
"""
import json
import re
import sys


def main():
    data = open(sys.argv[1], "rb").read()
    objs = {int(m.group(1)): m.group(2) for m in re.finditer(rb"(\d+) 0 obj\s*(.*?)endobj", data, re.S)}

    def kids(obj_id):
        body = objs[obj_id]
        if re.search(rb"/Type\s*/Pages\b", body):
            ref = re.search(rb"/Kids\s*\[([^\]]*)\]", body).group(1)
            order = []
            for k in re.findall(rb"(\d+) 0 R", ref):
                order += kids(int(k))
            return order
        return [obj_id]

    catalog = next(b for b in objs.values() if re.search(rb"/Type\s*/Catalog", b))
    pages_root = int(re.search(rb"/Pages\s+(\d+) 0 R", catalog).group(1))
    page_index = {pid: i + 1 for i, pid in enumerate(kids(pages_root))}
    dests_ref = re.search(rb"/Dests\s+(\d+) 0 R", catalog)
    result = {}
    if dests_ref:
        body = objs[int(dests_ref.group(1))]
        for name, pid in re.findall(rb"/([^\s/\[\]()<>]+)\s*\[\s*(\d+) 0 R", body):
            key = re.sub(rb"#([0-9A-Fa-f]{2})", lambda m: bytes([int(m.group(1), 16)]), name).decode("utf-8")
            result[key] = page_index.get(int(pid), "")
    json.dump(result, open(sys.argv[2], "w"), indent=0, sort_keys=True)
    print(f"{len(result)} destinations, {len(page_index)} pages")


if __name__ == "__main__":
    main()
