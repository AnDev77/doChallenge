"""Independent private acceptance: raw provider JSON -> Decimal calculations -> stored draft.

Does not generate/approve content or call providers. Semantic attribution still needs review.
"""
from pathlib import Path
from decimal import Decimal, ROUND_HALF_UP
from datetime import datetime
from zoneinfo import ZoneInfo
import json
import hashlib
import sys

run = Path(sys.argv[1])
load = lambda p: json.loads(p.read_text(encoding="utf-8"), parse_float=Decimal)
draft = load(run / "draft.json")
payload = draft["payload"]
symbol = payload["symbol"]
meta = load(run / "capture" / f"{symbol}-capture.json")
root = run / "capture"
manifest_file = root / meta["manifestSha256"][:2] / f'{meta["manifestSha256"]}.json'
assert hashlib.sha256(manifest_file.read_bytes()).hexdigest() == meta["manifestSha256"]
manifest = load(manifest_file)
raw_bars, sessions = {}, set()
for page in manifest["pages"]:
    path = root / page["rawKey"]
    assert hashlib.sha256(path.read_bytes()).hexdigest() == page["rawSha256"]
    raw = load(path)
    if page["endpoint"] == "/v2/stocks/bars":
        values = raw["bars"]
        if isinstance(values, dict):
            values = values[symbol]
        for bar in values:
            day = datetime.fromisoformat(bar["t"].replace("Z", "+00:00")).astimezone(ZoneInfo("America/New_York")).date().isoformat()
            assert day not in raw_bars
            raw_bars[day] = bar
    if page["endpoint"] == "/v2/calendar":
        sessions.update(item["date"] for item in raw)
assert payload["fixture"] is False
assert meta["inputSha256"] == payload["provenance"]["inputSha256"]
date = payload["sessionDate"]
history = sorted(day for day in sessions if day < date)
assert len(history) >= 20
previous_day = history[-1]
current, previous = raw_bars[date], raw_bars[previous_day]
q = Decimal("0.000001")
close, prior_close = Decimal(current["c"]), Decimal(previous["c"])
change = ((close - prior_close) * 100 / prior_close).quantize(q, rounding=ROUND_HALF_UP)
volume = (Decimal(current["v"]) * 20 / sum(Decimal(raw_bars[day]["v"]) for day in history[-20:])).quantize(q, rounding=ROUND_HALF_UP)
for key, expected in {"close": close, "previousClose": prior_close, "returnPct": change, "volumeRatio20d": volume}.items():
    assert Decimal(str(payload["market"][key])) == expected, key
assert payload["market"]["direction"] == ("UP" if close > prior_close else "DOWN" if close < prior_close else "FLAT")
catalog = {n["id"]: n for n in payload["numberCatalog"]}
if "volumeWindowSessions" in catalog:
    assert catalog["volumeWindowSessions"]["value"] == "20"
    assert len(history[-20:]) == 20
evidence = {s["id"]: s for s in payload["evidence"]}
feedback = None
if payload["provenance"].get("reviewFeedbackSha256"):
    feedback_bytes = (run / "review-feedback.json").read_bytes()
    assert hashlib.sha256(feedback_bytes).hexdigest() == payload["provenance"]["reviewFeedbackSha256"]
    feedback = json.loads(feedback_bytes)
    assert feedback["inputSha256"] == payload["provenance"]["inputSha256"]
    assert feedback["searchManifestSha256"] == payload["provenance"]["searchManifestSha256"]
    assert set(feedback.get("backgroundEvidenceIds", [])) <= set(feedback.get("excludeFromPriceContext", []))
    for background_id in feedback.get("backgroundEvidenceIds", []):
        assert evidence[background_id]["temporalRole"] == "BACKGROUND"
        assert evidence[background_id]["temporalRoleBasis"] == "REVIEW_FEEDBACK_BACKGROUND"
source_text = {}
for source in payload["evidence"]:
    if source["kind"] != "NEWS":
        continue
    articles = [a for a in manifest["news"] if a["canonicalUrl"] == source["url"] and a["headline"] == source["title"]]
    assert len(articles) == 1, "Cited incremental article differs from independently captured news"
    article = articles[0]
    source_text[source["id"]] = "\n".join((article["headline"], article["summary"], article["body"]))
    assert source["publishedAt"] == article["publishedAt"]
quote_count = fact_count = 0
for section in payload["sections"]:
    for claim in section["claims"]:
        for fact in claim["factIds"]:
            number = catalog[fact]
            assert number["display"] in claim["text"]
            if number["kind"] == "SOURCE_NUMBER":
                assert number["sourceSpan"] in source_text[number["evidenceId"]]
                if number["unit"] == "MONTH":
                    months = "January February March April May June July August September October November December".split()
                    assert int(number["value"]) == months.index(number["sourceSpan"]) + 1
                if "-cardinal-" in number["id"]:
                    words = "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen twenty".split()
                    assert int(number["value"]) == words.index(number["sourceSpan"].lower())
                assert any(q["evidenceId"] == number["evidenceId"] and number["sourceSpan"].lower() in q["text"].lower() for q in claim["quotes"])
            fact_count += 1
        for quote in claim["quotes"]:
            assert quote["evidenceId"] in claim["evidenceIds"]
            if quote["evidenceId"] in source_text:
                assert quote["text"] in source_text[quote["evidenceId"]]
            quote_count += 1
        if section["id"] == "priceContext":
            assert all(evidence[e]["temporalRole"] != "AFTER_CLOSE" for e in claim["evidenceIds"] if e in evidence)
            assert "returnPct" in claim["factIds"]
            if feedback:
                assert not set(claim["evidenceIds"]) & set(feedback.get("excludeFromPriceContext", []))
result = {"symbol": symbol, "sessionDate": date, "previousSessionDate": previous_day,
          "rawPagesVerified": len(manifest["pages"]), "close": str(close), "previousClose": str(prior_close),
          "returnPct": str(change), "volumeRatio20d": str(volume), "checkedFactReferences": fact_count,
          "checkedQuotes": quote_count, "numericAndLiteralChecks": "PASSED", "semanticReview": "REQUIRED",
          "modelVersion": payload["provenance"]["modelVersion"], "dataStatus": payload["dataStatus"]}
(run / "verification.json").write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print(json.dumps(result, ensure_ascii=False))
