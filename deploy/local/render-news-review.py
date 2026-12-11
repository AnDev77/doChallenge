"""Private local acceptance report. No provider calls, approval, or invented prices."""
import json
import sys
from pathlib import Path

text = Path(sys.argv[1]).read_text(encoding="utf-8")
decoder = json.JSONDecoder()
document = None
for offset, char in enumerate(text):
    if char != "{":
        continue
    try:
        candidate, _ = decoder.raw_decode(text, offset)
        if isinstance(candidate, dict) and "publicationId" in candidate and "payload" in candidate:
            document = candidate
            break
    except json.JSONDecodeError:
        continue
if document is None:
    raise SystemExit("LOCAL_NEWS_REVIEW_DOCUMENT_MISSING")
payload = document["payload"]
if payload.get("fixture") is not False or document["status"] != "REVIEW":
    raise SystemExit("LOCAL_NEWS_REVIEW_NOT_ACTUAL_DRAFT")
directory = Path(sys.argv[2])
(directory / "draft.json").write_text(json.dumps(document, ensure_ascii=False, indent=2), encoding="utf-8")
labels = {"news": "뉴스 요약", "priceContext": "상승·하락과 관련된 근거", "background": "이전 자료의 배경", "risks": "반대 근거와 위험", "unknowns": "아직 확인하지 못한 점"}
sources = {source["id"]: source for source in payload["evidence"]}
quote_budget = {}
lines = [f'# {payload["symbol"]} — {payload["title"]}', "", "실제 공급자 입력으로 생성한 검토 전 초안. 공개·내용 검토 완료를 뜻하지 않습니다.", "",
         f'거래일: {payload["sessionDate"]} / 자료 기준: {payload["asOf"]}',
         f'검토 ID: {document["publicationId"]} / SHA256: {document["contentSha256"]}', "", "## 관측 수치", ""]
for number in payload["numberCatalog"]:
    if number.get("kind") == "MARKET_FACT":
        lines.append(f'- {number["id"]}: {number.get("display", number.get("value"))}')
for section in payload["sections"]:
    lines.extend(["", f'## {labels[section["id"]]}', ""])
    if not section["claims"]:
        lines.append("이 항목에 검증된 문장이 없습니다.")
    for claim in section["claims"]:
        lines.append(f'- [{claim["linkStrength"]}] {claim["text"]} (근거: {", ".join(claim["evidenceIds"]) or "없음"})')
        for quote in claim["quotes"]:
            url = sources.get(quote["evidenceId"], {}).get("url", quote["evidenceId"])
            remaining = quote_budget.get(url, 20)
            if remaining > 0:
                words = quote["text"].split()
                excerpt = " ".join(words[:remaining])
                quote_budget[url] = remaining - min(remaining, len(words))
                lines.append(f'  - 공급본문 발췌: {excerpt}' + (" …" if len(words) > remaining else ""))
lines.extend(["", "## 인용 출처", ""])
for evidence in payload["evidence"]:
    lines.extend([f'- {evidence["id"]}: [{evidence["title"]}]({evidence["url"]}) — {evidence["publisher"]}',
                  f'  - 피드 시각 {evidence["publishedAt"]} / 최초 관측 {evidence["fetchedAt"]} / {evidence["temporalRole"]}',
                  f'  - 원본 SHA256 {evidence["rawSha256"]} / 버전 {evidence["sourceVersionId"]}'])
(directory / "review.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
print("LOCAL_NEWS_PRIVATE_REVIEW_WRITTEN")
