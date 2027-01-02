#!/usr/bin/env python3
import sqlite3, re, sys

DB_PATH = "/var/lib/kestrel/kestrel.db"

def extract_pos(text):
    if not text:
        return None
    m = re.search(r"(?:book|volume|vol\.?)\s*(\d+)", text, re.I)
    if m:
        return float(m.group(1))
    m = re.search(r"^(\d+)\s*[-:]", text)
    if m:
        return float(m.group(1))
    m = re.search(r"\b(?:II|III|IV|V|VI|VII|VIII|IX|X)\b", text)
    if m:
        romans = {"II": 2.0, "III": 3.0, "IV": 4.0, "V": 5.0, "VI": 6.0, "VII": 7.0, "VIII": 8.0, "IX": 9.0, "X": 10.0}
        return romans.get(m.group(0))
    m = re.search(r"(\d+)(?:\s*:.*)?$", text)
    if m:
        return float(m.group(1))
    return None

cradle_order = {
    "unsouled": 1.0, "soulsmith": 2.0, "blackflame": 3.0, "skysworn": 4.0,
    "ghostwater": 5.0, "underlord": 6.0, "uncrowned": 7.0, "wintersteel": 8.0,
    "bloodline": 9.0, "reaper": 10.0, "dreadgod": 11.0, "waybound": 12.0
}

def autostruct():
    con = sqlite3.connect(DB_PATH)
    cur = con.cursor()

    checked_count = cur.execute("SELECT COUNT(*) FROM books WHERE is_checked = 1").fetchone()[0]
    total_count = cur.execute("SELECT COUNT(*) FROM books").fetchone()[0]

    # Only process books that are NOT checked/verified
    books = cur.execute(
        "SELECT id, title, author, series, series_position, asin, file_path FROM books WHERE is_checked = 0 OR is_checked IS NULL"
    ).fetchall()
    
    if not books:
        print(f"All books in library are checked/locked ({checked_count}/{total_count}). Skipping.")
        return 0

    print(f"Evaluating {len(books)} unchecked books (Skipping {checked_count} verified/locked books)...")
    updated_count = 0

    for bid, title, author, series, pos, asin, fpath in books:
        target_pos = extract_pos(title) or extract_pos(fpath)
        lower = (title or "").lower()
        fpath_lower = (fpath or "").lower()

        # Check cradle mapping
        for name, c_pos in cradle_order.items():
            if lower.startswith(name) or f": {name}" in lower or f"- {name}" in lower or f" {name}" in lower or f"/{name}" in fpath_lower:
                target_pos = c_pos
                break

        # Check monarch mapping
        if "monarch" in lower or "monarch" in fpath_lower or "ascension" in lower:
            inferred_series = "RE: Monarch"
            if "prince out of time" in lower or "01 - monarch" in fpath_lower:
                target_pos = 1.0
            elif "forgotten sanctum" in lower or "02 - monarch" in fpath_lower:
                target_pos = 2.0
            elif "whitefall" in lower:
                target_pos = 3.0
            elif "ascension" in lower:
                target_pos = 4.0

        # Determine clean series name
        inferred_series = series
        if not inferred_series or inferred_series in ("Untitled", "Unknown"):
            if "ten realms" in lower or "the ten realms" in fpath_lower:
                inferred_series = "The Ten Realms"
            elif "cradle" in lower or "cradle" in fpath_lower:
                inferred_series = "Cradle"
            elif "he who fights with monsters" in lower or "he who fights with monsters" in fpath_lower:
                inferred_series = "He Who Fights with Monsters"
            elif "monarch" in lower or "monarch" in fpath_lower:
                inferred_series = "RE: Monarch"
            elif "skill-grinder" in lower or "skill-grinder" in fpath_lower:
                inferred_series = "The Stubborn Skill-Grinder in a Time Loop"
            elif "destiny's crucible" in lower or "destiny's crucible" in fpath_lower:
                inferred_series = "Destiny's Crucible"

        # Standardize known series names
        if inferred_series:
            inferred_series = inferred_series.strip()
            if "The Ten Realms" in inferred_series:
                inferred_series = "The Ten Realms"
            elif "Monarch" in inferred_series or "Ascension" in inferred_series:
                inferred_series = "RE: Monarch"
            elif "Skill-Grinder" in inferred_series:
                inferred_series = "The Stubborn Skill-Grinder in a Time Loop"
            elif "Cradle" in inferred_series:
                inferred_series = "Cradle"
            elif "He Who Fights with Monsters" in inferred_series:
                inferred_series = "He Who Fights with Monsters"

        # Position determination: target_pos takes priority over everything else!
        final_pos = target_pos if target_pos is not None else pos

        # Author determination
        final_author = author
        if not final_author or final_author in ("Unknown Author", "Untitled"):
            if inferred_series == "Cradle":
                final_author = "Will Wight"
            elif inferred_series == "He Who Fights with Monsters":
                final_author = "Shirtaloon, Travis Deverell"
            elif inferred_series == "The Stubborn Skill-Grinder in a Time Loop":
                final_author = "Nemestic"
            elif inferred_series == "RE: Monarch":
                final_author = "J. McCoy"
            elif inferred_series == "The Ten Realms":
                final_author = "Michael Chatfield"
            elif inferred_series == "Destiny's Crucible":
                final_author = "Olan Thorensen"

        # If series, position, or author changed, update DB
        if inferred_series != series or final_pos != pos or final_author != author:
            cur.execute(
                "UPDATE books SET series = ?, series_position = ?, author = ? WHERE id = ?",
                (inferred_series, final_pos, final_author, bid)
            )
            updated_count += 1
            print(f"  [+] Structured: {title[:32]} -> Series: '{inferred_series}' #{final_pos} (Author: {final_author})")

    con.commit()
    print(f"Updated {updated_count} books. ({checked_count} books checked/skipped).")
    return 0

if __name__ == "__main__":
    sys.exit(autostruct())
