import mysql.connector

conn = mysql.connector.connect(host='localhost', user='root', password='root', database='beneficiary_system_v2', port=3306)
cur = conn.cursor(dictionary=True)

cur.execute("DESCRIBE government_schemes")
print("Columns in government_schemes:")
for col in cur.fetchall():
    print(f"  {col['Field']} ({col['Type']})")

cur.execute("""
    SELECT *
    FROM government_schemes 
    WHERE scheme_name LIKE '%Central Sector Scheme of Scholarship%' 
       OR scheme_name LIKE '%PM-USP%' 
       OR scheme_name LIKE '%PM USP%'
       OR scheme_name LIKE '%College and University Students%'
""")

rows = cur.fetchall()
print(f"\nFound {len(rows)} matching schemes:")
for r in rows:
    print(f"ID: {r['id']} | Name: {r['scheme_name']}")
    for k, v in r.items():
        if k in ['scheme_name', 'brief_description', 'description', 'benefits', 'eligibility', 'documents_required', 'category', 'target_beneficiary', 'level', 'state']:
            print(f"  {k}: {str(v)[:200]}")
    print("-" * 60)

# Check workflow 51
print("\n--- Inspecting Workflow 51 ---")
cur.execute("SELECT * FROM beneficiary_workflows WHERE id = 51")
wf = cur.fetchone()
if wf:
    for k, v in wf.items():
        print(f"  {k}: {v}")

print("\n--- Inspecting workflow_schemes for workflow 51 ---")
cur.execute("SELECT * FROM workflow_schemes WHERE workflow_id = 51")
ws = cur.fetchall()
for r in ws:
    print(f"  {r}")

conn.close()
