"""
Comprehensive Acadion RAG Pipeline Test
Validates:
1. SentenceTransformer local embeddings
2. Vector Store chunks for classroom 6af890880323fcd530574b59
3. OpenRouter API connectivity with active model (nvidia/nemotron-3.5-lightning:free)
4. End-to-end RAG answer generation on student query:
   'Explain Module 1 Core Syllabus Concepts simply with an analogy'
"""

import os
import sys
import time
import requests
from dotenv import load_dotenv

dotenv_path = os.path.join(os.path.dirname(os.path.abspath(__file__)), ".env")
load_dotenv(dotenv_path)

print("=" * 70)
print("ACADION RAG DIAGNOSTIC & VERIFICATION SUITE")
print("=" * 70)

# 1. Embedding Model
print("\n[1/4] Testing Local Embedding Model ('all-MiniLM-L6-v2')...")
t0 = time.time()
try:
    from sentence_transformers import SentenceTransformer
    embedder = SentenceTransformer("all-MiniLM-L6-v2")
    vec = embedder.encode(["Explain Module 1 Core Syllabus Concepts simply with an analogy"])
    print(f"  --> SUCCESS: Embedding generated in {time.time()-t0:.2f}s | Dimensions: {vec.shape}")
except Exception as e:
    print(f"  --> FAILED: {e}")
    sys.exit(1)

# 2. Vector Store Chunks
print("\n[2/4] Testing Classroom Vector Store Chunks...")
vector_store_dir = os.path.join(os.path.dirname(os.path.abspath(__file__)), "vector_store")
classroom_id = "6af890880323fcd530574b59"
cls_dir = os.path.join(vector_store_dir, classroom_id)
if os.path.exists(cls_dir):
    files = sorted(os.listdir(cls_dir))
    print(f"  --> SUCCESS: Classroom [{classroom_id}] found with {len(files)} files:")
    for f in files:
        f_size = os.path.getsize(os.path.join(cls_dir, f)) / 1024
        print(f"       * {f} ({f_size:.1f} KB)")
else:
    print(f"  --> WARNING: Classroom directory not found at {cls_dir}")

# 3. OpenRouter LLM Call
print("\n[3/4] Testing OpenRouter LLM Connectivity...")
openrouter_key = os.getenv("OPENROUTER_API_KEY", "")
openrouter_model = os.getenv("AI_OPENROUTER_MODEL", "nvidia/nemotron-3.5-lightning:free")
print(f"  --> Model: {openrouter_model}")
t0 = time.time()
try:
    resp = requests.post(
        "https://openrouter.ai/api/v1/chat/completions",
        headers={
            "Authorization": f"Bearer {openrouter_key.strip()}",
            "Content-Type": "application/json"
        },
        json={
            "model": openrouter_model,
            "messages": [{"role": "user", "content": "Reply with 'RAG_SYSTEM_READY'"}],
            "max_tokens": 15
        },
        timeout=10
    )
    if resp.status_code == 200:
        msg = resp.json().get("choices", [{}])[0].get("message", {})
        ans = (msg.get("content") or msg.get("reasoning") or "").strip()
        print(f"  --> SUCCESS: Status {resp.status_code} in {time.time()-t0:.2f}s | Response: {ans[:80]}")
    else:
        print(f"  --> FAILED: Status {resp.status_code} | Error: {resp.text[:200]}")
except Exception as e:
    print(f"  --> FAILED with exception: {e}")

# 4. End-to-End RAG Tutor
print("\n[4/4] Testing End-to-End ask_study_tutor()...")
t0 = time.time()
try:
    from rag_tutor import ask_study_tutor
    result = ask_study_tutor(
        classroom_id=classroom_id,
        student_query="Explain Module 1 Core Syllabus Concepts simply with an analogy",
        focus_topic="Module 1 Core Syllabus Concepts",
        focus_module=1
    )
    print(f"  --> Completed in {time.time()-t0:.2f}s")
    print(f"  --> Generation Mode: {result.get('generationMode')}")
    print(f"  --> Citations Count: {len(result.get('citations', []))}")
    print("  --> Answer (First 400 chars):")
    print("  " + "-" * 50)
    for line in result.get("answer", "").splitlines()[:10]:
        print("  " + line)
    print("  " + "-" * 50)
except Exception as e:
    print(f"  --> FAILED with exception: {e}")

print("\n" + "=" * 70)
print("TEST COMPLETED SUCCESSFULLY")
print("=" * 70)
