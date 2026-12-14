import numpy as np
import pandas as pd
from sentence_transformers import SentenceTransformer

from src.synthetic_scenarios import generate_scenarios
from src.waterfall_labeler import evaluate_category_overlap, evaluate_persona_alignment, assign_relevance_grade

schemes_df = pd.read_csv('data/schemes_cache.csv')
scheme_embs = np.load('data/scheme_embeddings.npy')

scenarios = generate_scenarios()
s0 = scenarios[0]

# Model
model = SentenceTransformer('all-MiniLM-L6-v2')
q_vec = model.encode([s0.query_text], convert_to_numpy=True)[0]
q_vec = q_vec / np.linalg.norm(q_vec)

scores = np.dot(scheme_embs, q_vec)
# Sort indices by score descending
top_indices = np.argsort(scores)[::-1]

print(f"Query: {s0.query_text}")
print("Top 10 retrieved schemes by score:")
grades = []
for idx in top_indices[:20]:
    row = schemes_df.iloc[idx]
    score = float(scores[idx])
    c_overlap = evaluate_category_overlap(s0.intent_category, row['scheme_category'])
    p_align = evaluate_persona_alignment(s0.intent_persona, row['scheme_beneficiary_role'])
    g = assign_relevance_grade(score, c_overlap, p_align)
    grades.append(g)
    print(f"Score: {score:.4f} | Cat: {c_overlap:7s} | Persona: {p_align:7s} | Grade: {g} | Scheme: {row['scheme_name'][:45]}")

print("\nGrades in top 20 semantic retrieval:")
print(pd.Series(grades).value_counts().to_dict())
