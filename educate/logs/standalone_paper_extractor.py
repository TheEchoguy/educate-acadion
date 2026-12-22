"""
Standalone Generic Question Paper Extractor
Exclusively for Standalone Teaching Tools -> Question Papers & Evaluation Studio.
Completely isolated from Classroom IA Marks Ingestion / Blueprint endpoints.

Design principles:
- Zero hardcoded defaults (no fixed course codes, subjects, semesters, exam types, or marks).
- Dynamic metadata extraction from document header labels (returns None when absent).
- Generic table/line-layout parser supporting arbitrary Q-numbers, sub-questions (a, b, c, d, ...),
  Roman sub-items preserved inside parent sub-question text, variable marks, and explicit OR choice groups.
- Clean word-boundary (\\b) topic synthesis with optional LLM batch refinement.
"""

import os
import json
import re
from typing import Optional, List, Dict, Any, Tuple
from dotenv import load_dotenv

load_dotenv()

ROMAN_TO_INT = {
    "I": 1, "II": 2, "III": 3, "IV": 4,
    "V": 5, "VI": 6, "VII": 7, "VIII": 8,
    "IX": 9, "X": 10
}

ORDINAL_TO_INT = {
    "first": 1, "second": 2, "third": 3, "fourth": 4,
    "fifth": 5, "sixth": 6, "seventh": 7, "eighth": 8,
    "1st": 1, "2nd": 2, "3rd": 3, "4th": 4,
    "5th": 5, "6th": 6, "7th": 7, "8th": 8
}


def get_openrouter_client():
    api_key = os.getenv("OPENROUTER_API_KEY", "").strip()
    if not api_key:
        return None
    try:
        from openai import OpenAI
        return OpenAI(
            base_url="https://openrouter.ai/api/v1",
            api_key=api_key,
        )
    except Exception as e:
        print(f"[Standalone Extractor OpenRouter Init Warning]: {e}")
        return None


def _normalize_semester(raw: Optional[str]) -> Optional[str]:
    if not raw:
        return None
    s = raw.strip()
    # Check ordinal / word form first
    low = s.lower()
    for token, num in ORDINAL_TO_INT.items():
        if re.search(rf"\b{re.escape(token)}\b", low):
            return str(num)
    # Check Roman numerals (ordered longest first so VIII matches before V/I)
    for rom in ("VIII", "VII", "VI", "IV", "III", "II", "IX", "X", "V", "I"):
        if re.search(rf"\b{rom}\b", s, re.IGNORECASE):
            return str(ROMAN_TO_INT[rom])
    # Check plain digit 1-8 (or 1-10)
    m = re.search(r"\b([1-9]|10)\b", s)
    if m:
        return m.group(1)
    return None


def _normalize_exam_info(exam_name: Optional[str]) -> Tuple[Optional[str], Optional[int]]:
    if not exam_name:
        return None, None
    cleaned = re.sub(r"\s+", " ", exam_name).strip()
    # Normalize dash variants
    cleaned = cleaned.replace("–", "-").replace("—", "-")
    internal_no = None
    if re.search(r"\b(III|3)\b", cleaned, re.IGNORECASE) and re.search(r"(internal|ia|cie|test|mid)", cleaned, re.IGNORECASE):
        internal_no = 3
    elif re.search(r"\b(II|2)\b", cleaned, re.IGNORECASE) and re.search(r"(internal|ia|cie|test|mid)", cleaned, re.IGNORECASE):
        internal_no = 2
    elif re.search(r"\b(I|1)\b", cleaned, re.IGNORECASE) and re.search(r"(internal|ia|cie|test|mid)", cleaned, re.IGNORECASE):
        internal_no = 1
    elif re.search(r"(semester\s*end|\bSEE\b|end\s*semester|final\s*exam)", cleaned, re.IGNORECASE):
        internal_no = 4
    return cleaned, internal_no


def _clean_header_value(val: Optional[str]) -> Optional[str]:
    if not val:
        return None
    v = re.sub(r"\s+", " ", val).strip(" :-–—|\t")
    return v if v else None


def extract_metadata_generic(document_text: str) -> Dict[str, Any]:
    """
    Extracts metadata strictly from explicit header labels in the document.
    Never invents or falls back to hardcoded defaults.
    """
    if not document_text:
        return {
            "collegeName": None,
            "subject": None,
            "subjectCode": None,
            "examName": None,
            "semester": None,
            "maxMarks": None,
            "duration": None,
            "date": None,
            "internalNo": None,
            "paperCategory": "ASSESSMENT",
            "paperFormat": "THEORY",
        }

    # Restrict header scan to lines before the question body starts (first ~30 lines)
    all_lines = [l.strip() for l in document_text.splitlines() if l.strip()]
    header_lines = all_lines[:30]
    header_text = "\n".join(header_lines)

    # College / Institution name
    college = None
    for line in header_lines[:6]:
        if re.search(r"\b(INSTITUTE|COLLEGE|UNIVERSITY|SCHOOL|POLYTECHNIC|ACADEMY)\b", line, re.IGNORECASE) and len(line) < 120:
            college = _clean_header_value(line)
            break

    # Course / Subject Title
    subject = None
    subj_stop = r"(?=\s+(?:Course\s*Code|Subject\s*Code|Paper\s*Code|\bCode\b|Date|Time|Duration|Max\.?\s*Marks|Maximum\s*Marks|Total\s*Marks|Semester|\bSem\b|$))"
    subj_m = re.search(
        rf"(?:Course\s*(?:Name|Title)|Subject\s*(?:Name|Title)|Course|Subject|Paper\s*Title)\s*[:\-–]\s*(.+?){subj_stop}",
        header_text,
        re.IGNORECASE,
    )
    if subj_m:
        candidate = _clean_header_value(subj_m.group(1))
        # Ensure we didn't accidentally capture the code label or instruction
        if candidate and len(candidate) <= 100 and not re.match(r"^(code|outcomes?|note)\b", candidate, re.IGNORECASE):
            subject = candidate

    # Course / Subject Code
    subject_code = None
    code_m = re.search(
        r"(?:Course\s*Code|Subject\s*Code|Paper\s*Code|\bCode)\s*[:\-–]\s*([A-Z0-9][A-Z0-9\-/]{2,15})\b",
        header_text,
        re.IGNORECASE,
    )
    if code_m:
        subject_code = code_m.group(1).strip().upper()

    # Semester (numeric, ordinal, or Roman numeral)
    semester = None
    sem_m = re.search(
        r"(?:Semester(?:\s*(?:&|and)\s*(?:Section|Sec|Branch))?|Sem\.?(?:\s*(?:&|and)\s*(?:Section|Sec|Branch))?)\s*[:\-–]\s*([^\n\r]{1,25})",
        header_text,
        re.IGNORECASE,
    )
    if sem_m:
        sem_val = sem_m.group(1)
        # Cut off trailing labels on the same line
        sem_val = re.split(r"\s+(?:Time|Duration|Max\.?\s*Marks|Date|Course|Subject)\b", sem_val, flags=re.IGNORECASE)[0]
        semester = _normalize_semester(sem_val)

    # Exam Category / Name
    exam_name = None
    internal_no = None
    exam_patterns = [
        r"(Internal\s+Assessment(?:\s+Test)?\s*[-–—]?\s*(?:III|II|I|[123])\b)",
        r"(\bIA\s*[-–—]?\s*(?:III|II|I|[123])\b)",
        r"(\bCIE\s*[-–—]?\s*(?:III|II|I|[123])\b)",
        r"(Mid\s*[-–—]?\s*(?:Term|Semester)(?:\s+(?:Exam(?:ination)?|Test))?(?:\s*[-–—]?\s*(?:III|II|I|[123]))?\b)",
        r"(Semester\s+End\s+Exam(?:ination)?\b)",
        r"(End\s+Semester\s+Exam(?:ination)?\b)",
        r"(Model\s+Exam(?:ination)?\b)",
        r"(Final\s+Exam(?:ination)?\b)",
    ]
    for pat in exam_patterns:
        em = re.search(pat, header_text, re.IGNORECASE)
        if em:
            exam_name, internal_no = _normalize_exam_info(em.group(1))
            break

    # Max Marks
    max_marks = None
    marks_m = re.search(
        r"(?:Max(?:imum)?\.?\s*Marks?|Total\s*Marks?)\s*[:\-–]\s*(\d+(?:\.\d+)?)",
        header_text,
        re.IGNORECASE,
    )
    if marks_m:
        try:
            max_marks = float(marks_m.group(1))
        except ValueError:
            max_marks = None

    # Duration / Time
    duration = None
    dur_m = re.search(
        r"\b(?:Time|Duration)\s*[:\-–]\s*([^\n\r]+?)(?=\s+(?:Max\.?\s*Marks|Maximum\s*Marks|Total\s*Marks|Date|Course|Subject|Semester)|\s*$)",
        header_text,
        re.IGNORECASE | re.MULTILINE,
    )
    if dur_m:
        duration = _clean_header_value(dur_m.group(1))

    # Date
    date_str = None
    date_m = re.search(r"\bDate\s*[:\-–]\s*(\d{1,2}[/\-.]\d{1,2}[/\-.]\d{2,4})\b", header_text, re.IGNORECASE)
    if date_m:
        date_str = date_m.group(1).strip()

    return {
        "collegeName": college,
        "subject": subject,
        "subjectCode": subject_code,
        "examName": exam_name,
        "semester": semester,
        "maxMarks": max_marks,
        "duration": duration,
        "date": date_str,
        "internalNo": internal_no,
        "paperCategory": "ASSESSMENT",
        "paperFormat": "THEORY",
    }


def _find_body_bounds(lines: List[str]) -> Tuple[int, int]:
    """
    Finds start index (after header/instructions/table column row) and
    end index (before trailing footer/CO legend/page footer).
    """
    table_header_re = re.compile(
        r"^(?:Q\.?\s*No\.?\s+Sub|Questions?\s+M(?:\s+L)?(?:\s+C)?\b|Q\.?\s*No\.?\s+Questions?\b|Sl\.?\s*No\.?\s+Questions?)",
        re.IGNORECASE,
    )
    section_re = re.compile(
        r"^(?:PART|SECTION|MODULE|UNIT)\s*[-–—:]?\s*([A-Z0-9]+(?:\s*(?:&|and)\s*[A-Z0-9]+)?)\b",
        re.IGNORECASE,
    )
    first_q_re = re.compile(
        r"^(?:(?:Q|Question)\.?\s*0?(\d{1,3})\b|(\d{1,2})\s*[\.\):]\s*[a-zA-Z\(])",
        re.IGNORECASE,
    )
    instruction_re = re.compile(
        r"^(?:Note\s*:|Instructions?\s*:|Answer\s+any|M\s*[-–—]\s*Marks)",
        re.IGNORECASE,
    )

    start_idx = 0
    for i, line in enumerate(lines):
        s = line.strip()
        if not s:
            continue
        if table_header_re.match(s):
            start_idx = i + 1
            break
        if section_re.match(s) and not instruction_re.match(s):
            # Look ahead to skip an immediately following table header line
            if i + 1 < len(lines) and table_header_re.match(lines[i + 1].strip()):
                start_idx = i
            else:
                start_idx = i
            break

    # If no table header / section marker found, start at first question line after header lines
    if start_idx == 0:
        for i, line in enumerate(lines):
            s = line.strip()
            if instruction_re.match(s):
                continue
            if re.match(r"^(?:Course|Subject|Semester|Sem|Date|Time|Duration|Max\.?\s*Marks)", s, re.IGNORECASE):
                continue
            if first_q_re.match(s):
                start_idx = i
                break

    footer_re = re.compile(
        r"^(?:At\s+the\s+end\s+of\s+the\s+course|Students?\s+will\s+be\s+able\s+to|"
        r"Course\s+Outcomes?\b|\(?CO[\'’]?s?\)?\s*:?\s*$|"
        r"CO\s*\d+\s*[:\-–]|Bloom[\'’]?s?\s+(?:Taxonomy|Level)\s+Legend|"
        r"Page\s+\d+\s+of\s+\d+)",
        re.IGNORECASE,
    )

    end_idx = len(lines)
    for i in range(start_idx, len(lines)):
        s = lines[i].strip()
        if i > start_idx + 1 and footer_re.match(s):
            end_idx = i
            break

    return start_idx, end_idx


# ==============================================================================
# CLEAN WORD-BOUNDARY TOPIC SYNTHESIS
# ==============================================================================

_LEADING_VERB_PATTERNS = [
    r"\bwhat\s+(?:do\s+you\s+mean\s+by|is\s+meant\s+by|is|are)\b",
    r"\bbriefly\s+(?:explain|describe|discuss|outline|state)\b",
    r"\bdraw\s+(?:and|&)\s+(?:explain|describe|label)\b",
    r"\bdefine\s+the\s+following(?:\s+terms)?(?:\s+with\s+examples?(?:\s+for\s+each)?)?\b",
    r"\bcompare\s+(?:and|&)\s+contrast\b",
    r"\bstate\s+(?:and|&)\s+prove\b",
    r"\blist\s+(?:out\s+)?(?:and|&)\s+explain\b",
    r"\blist\s+the\s+(?:advantages|features|differences|types|steps)\s+(?:of|and)?\b",
    r"\bwrite\s+(?:a\s+)?(?:short\s+)?notes?\s+on\b",
    r"\benumerate\s+(?:the\s+)?(?:step[\s\-]by[\s\-]step\s+approach\s+(?:for|to))?\b",
    r"\billustrate\s+(?:with\s+(?:a\s+)?(?:neat\s+)?diagram)?\b",
    r"\bexplain\s+(?:the\s+)?(?:working\s+of|concept\s+of|features\s+of|architecture\s+of|different\s+needs\s+for|role\s+of|key|need\s+for)?\b",
    r"\bdescribe\s+(?:the\s+)?(?:working\s+of|concept\s+of|architecture\s+of|major\s+steps(?:\s+involved)?\s+in|how)?\b",
    r"\bdiscuss\s+(?:the\s+)?(?:concept\s+of|use\s+of|its|their|how)?\b",
    r"\b(?:define|explain|describe|discuss|compare|contrast|derive|state|list|enumerate|outline|analyze|analyse|evaluate|identify|sketch|draw|show|find|calculate|determine|differentiate|distinguish)\b",
]

_STOP_WORDS = {
    "the", "a", "an", "of", "in", "on", "at", "by", "for", "to", "from", "with", "without",
    "and", "or", "as", "is", "are", "was", "were", "be", "been", "being", "its", "their",
    "this", "that", "these", "those", "it", "them", "they", "such", "how", "why", "what",
    "when", "where", "which", "who", "any", "two", "three", "four", "five", "each", "all",
    "into", "using", "used", "over", "between", "about", "also", "then", "than", "has", "have",
    "can", "will", "would", "should", "may", "neat", "suitable", "example", "examples",
    "diagram", "sketch", "figure", "respect", "terms", "following", "briefly", "complete",
    "basic", "idea", "different", "major", "involved", "process", "including", "value",
    "affects", "combined", "reducing", "evaluate", "evaluating", "given", "question",
}


def synthesize_topic_fallback(text: str) -> str:
    """
    Clean word-boundary topic synthesizer.
    Strictly strips complete leading imperative verbs with \\b boundaries so words
    are never mangled (e.g., never turns 'Explain' into 'N' or 'Discuss' into 'Scuss').
    """
    if not text or not text.strip():
        return "Core Topic"

    t = text.strip()
    # Strip any leftover leading question code
    t = re.sub(r"^(?:Q\.?\s*\d+\s*[\.\):\-]?\s*|\(?[a-zA-Z]\)?\s*[\.\):]\s*)+", "", t).strip()
    # Strip inline marks / bracketed notes
    t = re.sub(r"\[\s*\d+(?:\.\d+)?\s*(?:marks?|m)?\s*\]", "", t, flags=re.IGNORECASE).strip()
    # Strip trailing boilerplate clauses
    t = re.sub(
        r"(?i)\s*,?\s*(?:with\s+(?:a\s+)?(?:suitable|neat)\s+(?:example|examples|diagram|sketch)|"
        r"with\s+examples?|with\s+respect\s+to\s+[^\.]+|for\s+each|and\s+its\s+limitations?)\s*\.?\s*$",
        "",
        t,
    ).strip()

    # Check Roman sub-items: (i) ... (ii) ...
    roman_items = re.findall(r"\(\s*(?:i{1,3}|iv|v)\s*\)\s*([^\.;:\n\(\)]+)", t, flags=re.IGNORECASE)
    if len(roman_items) >= 2:
        parts = []
        for item in roman_items[:2]:
            clean_item = item.strip()
            for pat in _LEADING_VERB_PATTERNS:
                clean_item = re.sub(rf"^{pat}\s+", "", clean_item, flags=re.IGNORECASE).strip()
            words = _extract_meaningful_words(clean_item, max_words=3)
            if words:
                parts.append(" ".join(words))
        if parts:
            return " & ".join(parts)

    # Split into sentences and clean the primary sentence
    primary = re.split(r"[\.\?;:\n]", t)[0].strip()
    # Iteratively strip leading imperative verbs strictly at start-of-string word boundaries
    for _ in range(3):
        changed = False
        for pat in _LEADING_VERB_PATTERNS:
            new_primary = re.sub(rf"^{pat}\s+", "", primary, flags=re.IGNORECASE).strip()
            if new_primary != primary and len(new_primary) >= 3:
                primary = new_primary
                changed = True
                break
        if not changed:
            break

    words = _extract_meaningful_words(primary, max_words=6)
    if not words:
        words = _extract_meaningful_words(t, max_words=6)
    if words:
        return " ".join(words)
    return "Core Topic"


def _extract_meaningful_words(phrase: str, max_words: int = 6) -> List[str]:
    # Preserve acronyms and hyphenated terms (e.g. K-Nearest, SDN/NFV, PCA, SVM, IoT, M2M)
    cleaned = re.sub(r"[^a-zA-Z0-9\-\/\+\*&\s\(\)]", " ", phrase)
    raw_tokens = cleaned.split()
    kept = []
    for tok in raw_tokens:
        bare = tok.strip("(),-/")
        if not bare:
            continue
        low = bare.lower()
        if low in _STOP_WORDS:
            continue
        if len(bare) == 1 and low not in ("k", "a"):
            continue
        # Preserve acronyms or mixed-case technical tokens (IoT, M2M, KNN, SVM, PCA, SDN/NFV, MSE)
        if re.search(r"[A-Z]{2,}|[a-z][A-Z]|/", bare) or bare.upper() in ("IOT", "M2M", "KNN", "SVM", "PCA", "MSE", "SDN", "NFV", "SNMP", "SQL", "DBMS", "API", "CPU", "OS"):
            kept.append(bare)
        else:
            kept.append(bare.capitalize())
        if len(kept) >= max_words:
            break
    return kept


def synthesize_topics_batch(questions: List[Dict[str, Any]]) -> List[Dict[str, Any]]:
    """
    Uses OpenRouter LLM to synthesize clean 3-6 word grammatical topic titles
    strictly from each question's text. Falls back to clean word-boundary regex.
    """
    if not questions:
        return questions

    needs_llm = [
        {"id": q.get("questionId"), "text": (q.get("text") or q.get("prompt") or "").strip()}
        for q in questions
        if (q.get("text") or q.get("prompt") or "").strip()
        and (not q.get("topic") or q.get("topic") in ("General", "Core Topic", ""))
    ]

    topic_map: Dict[str, str] = {}
    client = get_openrouter_client()
    if client and needs_llm:
        prompt = (
            "Generate a concise, grammatically valid 3 to 6 word academic topic title for each exam question below.\n"
            "Rules:\n"
            "- Derive strictly from the question text.\n"
            "- Do NOT include instructional verbs like Explain, Define, Describe, Discuss, Compare, Draw.\n"
            "- Preserve technical acronyms properly (e.g., SVM, PCA, KNN, IoT, M2M, SDN/NFV, SNMP, MSE).\n"
            "- Return ONLY a JSON array: [{\"id\": \"Q1(a)\", \"topic\": \"...\"}]\n\n"
            "Questions:\n" + json.dumps(needs_llm, ensure_ascii=False)
        )
        try:
            model = os.getenv("AI_OPENROUTER_MODEL") or os.getenv("AI_MODEL_NAME") or "openrouter/free"
            resp = client.chat.completions.create(
                model=model,
                messages=[{"role": "user", "content": prompt}],
                temperature=0.0,
                timeout=20.0,
            )
            content = resp.choices[0].message.content.strip()
            content = re.sub(r"^```(?:json)?\s*", "", content, flags=re.IGNORECASE)
            content = re.sub(r"\s*```$", "", content).strip()
            arr = json.loads(content)
            if isinstance(arr, list):
                for item in arr:
                    qid = str(item.get("id", "")).strip()
                    top = str(item.get("topic", "")).strip()
                    if qid and top and len(top.split()) >= 2:
                        topic_map[qid] = top
        except Exception as e:
            print(f"[Standalone Topic Synth Notice]: LLM unavailable ({e}); using clean word-boundary fallback.")

    for q in questions:
        qid = str(q.get("questionId", ""))
        if qid in topic_map:
            q["topic"] = topic_map[qid]
        elif not q.get("topic") or q.get("topic") in ("General", "Core Topic", ""):
            q["topic"] = synthesize_topic_fallback(q.get("text") or q.get("prompt") or "")

    return questions


# ==============================================================================
# MARKS & CO EXTRACTION FROM TABLE ROWS
# ==============================================================================

def _strip_trailing_table_cols(raw_text: str) -> Tuple[str, Optional[float], Optional[str], Optional[str]]:
    """
    Extracts trailing table metadata columns (Marks, Bloom's Level, CO) from a question row.
    Supports:
      - '... 10 2 3'          (M L C)
      - '... 10 CO1 L2'       (Marks CO RBTL)
      - '... 10 L2 CO1'       (Marks RBTL CO)
      - '... 10 CO1'          (Marks CO)
      - '... 10 2'            (Marks L or Marks C)
      - '... [10 Marks]' / '(10M)'
    """
    text = raw_text.strip()
    marks: Optional[float] = None
    bloom: Optional[str] = None
    co: Optional[str] = None

    # Pattern 1: trailing Marks + CO + RBTL (e.g. "10 CO1 L2")
    m1 = re.search(r"^(.*?)\s+(\d{1,3}(?:\.\d+)?)\s+(CO\s*\d+)\s+(L\s*[1-6]|BL\s*[1-6])\s*$", text, re.IGNORECASE)
    if m1:
        return m1.group(1).strip(), float(m1.group(2)), m1.group(4).upper().replace(" ", ""), m1.group(3).upper().replace(" ", "")

    # Pattern 2: trailing Marks + RBTL + CO (e.g. "10 L2 CO1")
    m2 = re.search(r"^(.*?)\s+(\d{1,3}(?:\.\d+)?)\s+(L\s*[1-6]|BL\s*[1-6])\s+(CO\s*\d+)\s*$", text, re.IGNORECASE)
    if m2:
        return m2.group(1).strip(), float(m2.group(2)), m2.group(3).upper().replace(" ", ""), m2.group(4).upper().replace(" ", "")

    # Pattern 3: trailing M L C numeric columns (e.g. "10 2 3", "7 2 4", "5 2 4")
    m3 = re.search(r"^(.*?)\s+(\d{1,3}(?:\.\d+)?)\s+([1-6])\s+([1-6])\s*$", text)
    if m3:
        return m3.group(1).strip(), float(m3.group(2)), f"L{m3.group(3)}", f"CO{m3.group(4)}"

    # Pattern 4: trailing Marks + CO (e.g. "10 CO1")
    m4 = re.search(r"^(.*?)\s+(\d{1,3}(?:\.\d+)?)\s+(CO\s*\d+)\s*$", text, re.IGNORECASE)
    if m4:
        return m4.group(1).strip(), float(m4.group(2)), None, m4.group(3).upper().replace(" ", "")

    # Pattern 5: trailing inline bracketed marks "[10 Marks]", "(8M)", "[6]"
    m5 = re.search(r"^(.*?)\s*[\[\(]\s*(\d{1,3}(?:\.\d+)?)\s*(?:marks?|m)?\s*[\]\)]\s*$", text, re.IGNORECASE)
    if m5 and float(m5.group(2)) > 0:
        return m5.group(1).strip(), float(m5.group(2)), None, None

    # Pattern 6: trailing Marks + single digit L/C column (e.g. "10 2")
    m6 = re.search(r"^(.*?)\s+(\d{1,3}(?:\.\d+)?)\s+([1-6])\s*$", text)
    if m6:
        val = float(m6.group(2))
        if val >= 1:
            return m6.group(1).strip(), val, f"L{m6.group(3)}", None

    return text, marks, bloom, co


# ==============================================================================
# GENERIC TABLE / STRUCTURE STATE-MACHINE PARSER
# ==============================================================================

def _parse_theory_generic(lines: List[str]) -> List[Dict[str, Any]]:
    start_idx, end_idx = _find_body_bounds(lines)
    body_lines = lines[start_idx:end_idx]

    questions: List[Dict[str, Any]] = []
    # Track OR choice pairings dynamically: list of (group_label, set_of_parent_ids)
    current_section: Optional[str] = None
    pending_or_left_parent: Optional[str] = None
    or_groups: Dict[str, str] = {}  # parent_q -> "Q1 OR Q2"
    or_optional_with: Dict[str, str] = {}  # right_parent -> left_parent

    current_parent: Optional[str] = None
    current_sub: Optional[str] = None
    current_chunks: List[str] = []
    current_marks: Optional[float] = None
    current_co: Optional[str] = None
    current_bloom: Optional[str] = None
    in_or_transition = False

    def flush():
        nonlocal current_chunks, current_marks, current_co, current_bloom, current_sub
        if not current_parent or not current_chunks:
            current_chunks = []
            current_marks = None
            current_co = None
            current_bloom = None
            return

        raw = " ".join(current_chunks).strip()
        if len(raw) < 5:
            current_chunks = []
            return

        clean_text, trail_marks, trail_bloom, trail_co = _strip_trailing_table_cols(raw)
        marks = trail_marks if trail_marks is not None else current_marks
        bloom = trail_bloom or current_bloom
        co = trail_co or current_co

        # Ignore pure header / table-column noise
        low = clean_text.lower()
        if re.match(r"^(?:q\.?\s*no\.?|sub\s+questions?|marks\s+co)", low):
            current_chunks = []
            return

        qid = f"{current_parent}({current_sub})" if current_sub else current_parent

        # Section inference ONLY from actual header or CO tag present in the paper
        section = current_section
        if not section and co:
            section = co

        questions.append({
            "questionId": qid,
            "parentQuestion": current_parent,
            "subQuestion": current_sub,
            "text": clean_text,
            "prompt": clean_text,
            "marks": marks,
            "questionType": "THEORY",
            "section": section,
            "groupName": None,  # populated after OR pairs are resolved
            "optionalQuestion": False,
            "optionalWith": None,
            "maxAttempt": 1,
            "bloomLevel": bloom,
            "courseOutcome": co,
            "topic": None,
            "options": [],
        })

        current_chunks = []
        current_marks = None
        current_co = None
        current_bloom = None

    table_col_re = re.compile(
        r"^(?:Q\.?\s*No\.?|Sub\s+Questions?|Questions?\s+M\b|MARKS\s+CO|M\s+L\s+C\b|CO'?s?\s*/\s*RBTL)",
        re.IGNORECASE,
    )
    section_re = re.compile(
        r"^(PART\s*[-–—:]?\s*[A-Z0-9]+|SECTION\s*[-–—:]?\s*[A-Z0-9]+|MODULE\s*[-–—:]?\s*[0-9IVX]+(?:\s*(?:&|and)\s*[0-9IVX]+)?|UNIT\s*[-–—:]?\s*[0-9IVX]+(?:\s*(?:&|and)\s*[0-9IVX]+)?)",
        re.IGNORECASE,
    )
    or_re = re.compile(r"^\s*(?:OR|Either\s*/\s*Or)\s*$", re.IGNORECASE)

    # Combined main Q + sub-q on one line:
    # Branch A: "Q1(a) ...", "Q.01 a) ...", "1. (a) ...", "1. a) ..."
    combined_q_re_a = re.compile(
        r"^(?:(?:Q|Question)\.?\s*0*(\d{1,3})|0*(\d{1,3})\s*[\.\):])\s*[\(\[]?([a-h])[\)\.\]:]\s*(.*)$",
        re.IGNORECASE,
    )
    # Branch B: "Q.01 a Explain...", "Q1 a" (alone on line), "Q1 a Explain..."
    combined_q_re_b = re.compile(
        r"^(?:Q|Question)\.?\s*0*(\d{1,3})\s+([a-h])(?:\s+(.*))?$",
        re.IGNORECASE,
    )
    # Main Q alone on one line: "Q1", "Q.01", "Question 1", "1."
    main_q_only_re = re.compile(
        r"^(?:(?:Q|Question)\.?\s*0*(\d{1,3})[\.\):]?|0*(\d{1,3})[\.\):])\s*$",
        re.IGNORECASE,
    )
    # Main Q with text (no sub-question): "Q1 Explain...", "1. Explain..."
    main_q_text_re = re.compile(
        r"^(?:(?:Q|Question)\.?\s*0*(\d{1,3})[\.\):]?|0*(\d{1,3})[\.\):])\s+(.+)$",
        re.IGNORECASE,
    )
    # Sub-question only: "a", "b", "(a)", "b)", "c. ...", "b Explain..."
    # Strictly reject Roman numerals "(i)", "(ii)", "(iii)", "(iv)", "(v)" so they stay inside parent text!
    sub_q_standalone_re = re.compile(r"^\(?([a-h])\)?[\.\):]?\s*$")
    sub_q_line_re = re.compile(
        r"^(?:\(\s*([a-h])\s*\)|([a-h])\s*[\.\):]|([a-h])\s+(?=[A-Z]))\s*(.*)$"
    )
    roman_item_re = re.compile(r"^(?:\(\s*(?:i{1,3}|iv|vi{0,3}|ix|x)\s*\)|(?:i{1,3}|iv|v)\.)\s+", re.IGNORECASE)

    def register_new_parent(q_num: str):
        nonlocal current_parent, pending_or_left_parent, in_or_transition
        new_parent = f"Q{int(q_num)}"
        if in_or_transition and pending_or_left_parent and pending_or_left_parent != new_parent:
            group_label = f"{pending_or_left_parent} OR {new_parent}"
            or_groups[pending_or_left_parent] = group_label
            or_groups[new_parent] = group_label
            or_optional_with[new_parent] = pending_or_left_parent
            pending_or_left_parent = None
            in_or_transition = False
        current_parent = new_parent

    for raw_line in body_lines:
        line = raw_line.strip()
        if not line:
            continue

        if table_col_re.match(line):
            continue

        # Standalone CO / RBTL tokens on their own line (e.g. "CO1", "L2")
        if re.fullmatch(r"CO\s*\d+", line, re.IGNORECASE):
            co_val = line.upper().replace(" ", "")
            if current_chunks:
                current_co = co_val
            elif questions and not questions[-1].get("courseOutcome"):
                questions[-1]["courseOutcome"] = co_val
                if not questions[-1].get("section"):
                    questions[-1]["section"] = co_val
            continue
        if re.fullmatch(r"(?:L|BL)\s*[1-6]", line, re.IGNORECASE):
            bl_val = line.upper().replace(" ", "")
            if current_chunks:
                current_bloom = bl_val
            elif questions and not questions[-1].get("bloomLevel"):
                questions[-1]["bloomLevel"] = bl_val
            continue
        # Standalone numeric marks / level / CO tokens on their own line
        if re.fullmatch(r"\d{1,3}(?:\.\d+)?", line) and current_chunks:
            val = float(line)
            if current_marks is None and val > 0:
                current_marks = val
            elif current_bloom is None and 1 <= val <= 6 and val == int(val):
                current_bloom = f"L{int(val)}"
            elif current_co is None and 1 <= val <= 6 and val == int(val):
                current_co = f"CO{int(val)}"
            continue

        # Section / Part / Module header
        sec_m = section_re.match(line)
        if sec_m and len(line) < 60:
            flush()
            current_sub = None
            normalized_sec = re.sub(r"\s*[–—-]\s*", "-", sec_m.group(1).strip()).upper()
            normalized_sec = re.sub(r"\s+", " ", normalized_sec)
            current_section = normalized_sec
            in_or_transition = False
            pending_or_left_parent = None
            continue

        # OR choice separator
        if or_re.match(line):
            flush()
            current_sub = None
            if current_parent:
                pending_or_left_parent = current_parent
                in_or_transition = True
            continue

        # Combined main Q + sub-q
        comb_a = combined_q_re_a.match(line)
        comb_b = combined_q_re_b.match(line) if not comb_a else None
        if comb_a or comb_b:
            if comb_a:
                q_num = comb_a.group(1) or comb_a.group(2)
                sub_l = comb_a.group(3).lower()
                rest = (comb_a.group(4) or "").strip()
            else:
                q_num = comb_b.group(1)
                sub_l = comb_b.group(2).lower()
                rest = (comb_b.group(3) or "").strip()

            flush()
            register_new_parent(q_num)
            current_sub = sub_l
            if rest:
                current_chunks.append(rest)
            continue

        # Main Q only on line
        mq_only = main_q_only_re.match(line)
        if mq_only:
            flush()
            current_sub = None
            q_num = mq_only.group(1) or mq_only.group(2)
            register_new_parent(q_num)
            continue

        # Main Q followed by text (single-part question or first sub-part starting with lowercase?)
        mq_txt = main_q_text_re.match(line)
        if mq_txt:
            q_num = mq_txt.group(1) or mq_txt.group(2)
            rest = mq_txt.group(3).strip()
            # Guard against treating "2. M - Marks" or instruction lines as questions
            if re.match(r"^(?:M\s*[-–—]\s*Marks|Note|Answer\s+any)", rest, re.IGNORECASE):
                continue
            # Check if rest actually starts with sub-letter like "a Explain..."
            sub_in_rest = re.match(r"^[\(\[]?([a-h])[\)\.\]:\s]+(.*)$", rest)
            flush()
            register_new_parent(q_num)
            if sub_in_rest and not roman_item_re.match(rest):
                # Avoid misreading the English article "a " at start of a real sentence like "a system..."
                letter = sub_in_rest.group(1)
                after = sub_in_rest.group(2).strip()
                if letter == "a" and re.match(r"^[a-z]", after):
                    current_sub = None
                    current_chunks.append(rest)
                else:
                    current_sub = letter.lower()
                    if after:
                        current_chunks.append(after)
            else:
                current_sub = None
                current_chunks.append(rest)
            continue

        # Keep Roman numeral sub-items "(i)", "(ii)" INSIDE the parent sub-question text!
        if current_parent and roman_item_re.match(line):
            current_chunks.append(line)
            continue

        # Sub-question alone on its own line (e.g. "b", "c", "(a)")
        sub_alone = sub_q_standalone_re.match(line)
        if sub_alone and current_parent:
            letter = sub_alone.group(1).lower()
            is_next_sub = (current_sub is None) or (ord(letter) > ord(current_sub))
            if is_next_sub:
                flush()
                current_sub = letter
                continue

        # Sub-question continuation (handles blank Q.No. cell for 'b', 'c', 'd', etc.)
        sub_m = sub_q_line_re.match(line)
        if sub_m and current_parent:
            letter = (sub_m.group(1) or sub_m.group(2) or sub_m.group(3) or "").lower()
            rest = (sub_m.group(4) or "").strip()
            is_english_a = (sub_m.group(3) == "a" and rest and re.match(r"^[a-z]", rest))
            is_valid_letter = letter and (current_sub is None or ord(letter) > ord(current_sub))
            if not is_english_a and is_valid_letter:
                flush()
                current_sub = letter
                if rest:
                    current_chunks.append(rest)
                continue

        # Regular continuation line belonging to current question
        if current_parent:
            current_chunks.append(line)

    flush()

    # Apply resolved OR choice groups & optional relationships
    for q in questions:
        parent = q["parentQuestion"]
        if parent in or_groups:
            q["groupName"] = or_groups[parent]
            q["maxAttempt"] = 1
            if parent in or_optional_with:
                q["optionalQuestion"] = True
                q["optionalWith"] = or_optional_with[parent]
            else:
                q["optionalQuestion"] = False
                q["optionalWith"] = None

    return questions


def _calculate_effective_max_marks(questions: List[Dict[str, Any]]) -> float:
    """
    Computes total max marks dynamically:
    - For each choice group (e.g. 'Q1 OR Q2'), sums marks per parent question
      inside the group and takes the max (one full question per group).
    - Adds all mandatory (ungrouped) question marks.
    """
    total = 0.0
    grouped: Dict[str, Dict[str, float]] = {}

    for q in questions:
        m = float(q.get("marks") or 0.0)
        grp = q.get("groupName")
        parent = q.get("parentQuestion") or q.get("questionId")
        if grp:
            grouped.setdefault(grp, {})
            grouped[grp][parent] = grouped[grp].get(parent, 0.0) + m
        else:
            total += m

    for grp, parent_totals in grouped.items():
        if parent_totals:
            total += max(parent_totals.values())

    return round(total, 2)


def _try_parse_mcq(document_text: str) -> Optional[List[Dict[str, Any]]]:
    # Strong guard: real MCQ papers don't contain bracketed theory marks like [8M], [10M], [6] on sub-items
    if re.search(r"\[\s*(?:[4-9]|1\d|20)\s*(?:marks?|m)\s*\]", document_text, re.IGNORECASE):
        return None
    # Require explicit A/B/C/D option lines (must have at least one D option marker to avoid mistaking (a)(b)(c) theory parts)
    opt_indicators = len(re.findall(r"(?:^|\n|\s+)[\(\[]?[A-Da-d][\)\]\.\:]\s+", document_text))
    has_d_option = bool(re.search(r"(?:^|\n|\s+)[\(\[]?[Dd][\)\]\.\:]\s+", document_text))
    if opt_indicators < 4 or not has_d_option:
        return None

    q_split = re.compile(r"(?:^|\n)\s*(?:(?:Q|Question)\.?\s*0*(\d{1,3})|(\d{1,3}))\s*[\.\)\:\-]\s+", re.IGNORECASE)
    matches = list(q_split.finditer(document_text))
    if len(matches) < 2:
        return None

    questions = []
    for i, m in enumerate(matches):
        q_num = m.group(1) or m.group(2)
        block = document_text[m.end(): matches[i + 1].start() if i + 1 < len(matches) else len(document_text)].strip()
        first_opt = re.search(r"[\(\[]?([A-Da-d])[\)\]\.\:]\s+", block)
        if not first_opt:
            continue
        prompt = block[:first_opt.start()].strip()
        ans_m = re.search(r"(?:Ans(?:wer)?|Correct(?:\s+Option|\s+Answer)?|Key)\s*[:\-=]\s*[\(\[]?([A-Da-d])[\)\]]?", block, re.IGNORECASE)
        exp_m = re.search(r"(?:Explanation|Rationale|Solution)\s*[:\-=]\s*(.*?)$", block, re.IGNORECASE | re.DOTALL)
        opt_end = len(block)
        if ans_m and ans_m.start() > first_opt.start():
            opt_end = min(opt_end, ans_m.start())
        if exp_m and exp_m.start() > first_opt.start():
            opt_end = min(opt_end, exp_m.start())
        opts_text = block[first_opt.start():opt_end]
        opt_re = re.compile(r"[\(\[]?([A-Da-d])[\)\]\.\:]\s*(.*?)(?=[\(\[]?[A-Da-d][\)\]\.\:]\s*|$)", re.DOTALL)
        options = []
        seen = set()
        for k, body in opt_re.findall(opts_text):
            ku = k.upper()
            if ku in ("A", "B", "C", "D") and ku not in seen:
                seen.add(ku)
                options.append(f"{ku}) {body.strip()}")
        if len(options) >= 2:
            # Extract inline marks if present e.g. [2M] or (2 marks)
            mm = re.search(r"[\[\(]\s*(\d+(?:\.\d+)?)\s*(?:marks?|m)\s*[\]\)]", prompt, re.IGNORECASE)
            marks = float(mm.group(1)) if mm else 1.0
            questions.append({
                "questionId": f"Q{int(q_num)}",
                "parentQuestion": f"Q{int(q_num)}",
                "text": prompt,
                "prompt": prompt,
                "marks": marks,
                "questionType": "MCQ",
                "section": None,
                "groupName": None,
                "optionalQuestion": False,
                "optionalWith": None,
                "maxAttempt": 1,
                "options": options,
                "correctOption": ans_m.group(1).upper() if ans_m else None,
                "correctAnswer": ans_m.group(1).upper() if ans_m else None,
                "explanation": exp_m.group(1).strip() if exp_m else None,
                "topic": None,
            })

    return questions if len(questions) >= 2 else None


def _parse_with_llm(document_text: str) -> Optional[Dict[str, Any]]:
    client = get_openrouter_client()
    if not client or not document_text or len(document_text.strip()) < 20:
        return None

    prompt = f"""You are a generic academic examination paper parser.
Extract the metadata and ALL questions/sub-questions from the document text below.

RULES (CRITICAL):
1. Do NOT invent or assume any value not present in the document. Use null when missing.
2. Header metadata:
   - "subject": Course / Subject Title from header labels. null if missing.
   - "subjectCode": Alphanumeric Course / Subject Code from header labels. null if missing.
   - "semester": Normalized integer string "1"-"8" (convert Roman numerals like VI -> "6", ordinals like 7th -> "7"). null if missing.
   - "examName": Exact exam title from header (e.g. "Internal Assessment Test-II", "Semester End Examination"). null if missing.
   - "internalNo": 1/2/3 for IA-1/2/3, 4 for SEE/End-Sem, else null.
   - "maxMarks": Numeric value from header label (Max Marks / Total Marks). null if missing.
   - "date", "duration", "collegeName": from header, or null.
3. Questions:
   - Extract EVERY question and sub-question. Do NOT skip any leading or intermediate question.
   - Keep Roman sub-items like (i), (ii) inside their parent sub-question text.
   - Extract the EXACT mark value for each sub-question from the Marks / M column (do NOT assume 10M; do NOT confuse Bloom's Level L or CO column with Marks M).
   - If table rows have explicit OR separators between main questions (e.g. Q1 OR Q2), set "groupName": "Q1 OR Q2", and mark the alternative parent's sub-questions with "optionalQuestion": true and "optionalWith": "Q1".
   - Set "section" ONLY from actual section/part/module headers or CO tags present in the paper (e.g. "PART-A", "MODULE-2", "MODULE-3").
   - For "topic", generate a clean, grammatically valid 3 to 6 word concept title derived strictly from the question text (no instructional verbs).

Return ONLY valid JSON matching:
{{
  "metadata": {{
    "collegeName": null,
    "subject": null,
    "subjectCode": null,
    "examName": null,
    "semester": null,
    "date": null,
    "duration": null,
    "maxMarks": null,
    "internalNo": null
  }},
  "questions": [
    {{
      "questionId": "Q1(a)",
      "parentQuestion": "Q1",
      "text": "Full question text",
      "marks": 10.0,
      "questionType": "THEORY",
      "section": "PART-A",
      "groupName": "Q1 OR Q2",
      "optionalQuestion": false,
      "optionalWith": null,
      "maxAttempt": 1,
      "bloomLevel": "L2",
      "courseOutcome": "CO1",
      "topic": "Clean 3-6 Word Topic",
      "options": []
    }}
  ]
}}

Document Text:
\"\"\"{document_text[:10000]}\"\"\"
"""
    try:
        model = os.getenv("AI_OPENROUTER_MODEL") or os.getenv("AI_MODEL_NAME") or "openrouter/free"
        resp = client.chat.completions.create(
            model=model,
            messages=[{"role": "user", "content": prompt}],
            temperature=0.0,
            timeout=35.0,
        )
        content = resp.choices[0].message.content.strip()
        content = re.sub(r"^```(?:json)?\s*", "", content, flags=re.IGNORECASE)
        content = re.sub(r"\s*```$", "", content).strip()
        parsed = json.loads(content)
        if isinstance(parsed, dict) and parsed.get("questions"):
            return parsed
    except Exception as e:
        print(f"[Standalone LLM Parser Notice]: {e}")
    return None


def extract_standalone_paper(document_text: str) -> Dict[str, Any]:
    """
    Main entry point for standalone question paper extraction.
    1. Extracts metadata generically from header labels (no hardcoded defaults).
    2. Parses MCQs or structured Theory tables preserving ALL questions, variable marks,
       and explicit OR choice groups.
    3. Uses LLM fallback when structural parsing finds 0 questions or ambiguous metadata.
    4. Synthesizes clean 3-6 word topic titles using LLM batch or word-boundary regex.
    5. Computes maxMarks dynamically from questions if absent in header.
    """
    if not document_text or not document_text.strip():
        return {"metadata": extract_metadata_generic(""), "questions": []}

    metadata = extract_metadata_generic(document_text)
    questions: List[Dict[str, Any]] = []

    # 1. Try MCQ parser
    mcq_qs = _try_parse_mcq(document_text)
    if mcq_qs:
        questions = mcq_qs
        metadata["paperFormat"] = "MCQ"
        metadata["paperCategory"] = "QUIZ"
    else:
        # 2. Try generic structured theory parser
        questions = _parse_theory_generic(document_text.splitlines())

    # 3. If heuristic parser found nothing, or header metadata is missing key fields, try LLM
    if not questions:
        llm_res = _parse_with_llm(document_text)
        if llm_res and llm_res.get("questions"):
            questions = llm_res["questions"]
            llm_meta = llm_res.get("metadata") or {}
            for k in ("collegeName", "subject", "subjectCode", "examName", "semester", "date", "duration", "internalNo", "maxMarks"):
                if metadata.get(k) is None and llm_meta.get(k) is not None:
                    val = llm_meta[k]
                    if k == "semester":
                        val = _normalize_semester(str(val))
                    metadata[k] = val

    # 4. Clean topic synthesis (LLM batch if available, else clean word-boundary regex)
    questions = synthesize_topics_batch(questions)

    # 5. Dynamic max marks calculation if missing from header
    if metadata.get("maxMarks") is None or float(metadata.get("maxMarks") or 0) <= 0:
        computed = _calculate_effective_max_marks(questions)
        metadata["maxMarks"] = computed if computed > 0 else None

    return {
        "metadata": metadata,
        "questions": questions,
    }
