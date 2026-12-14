import mysql.connector

conn = mysql.connector.connect(host='localhost', user='root', password='root', database='beneficiary_system_v2')
cur = conn.cursor(dictionary=True)

cur.execute("SELECT id, raw_need, status FROM beneficiary_workflows WHERE id IN (51, 59)")
print("WORKFLOWS:")
for row in cur.fetchall():
    print(row)

cur.execute("SELECT id, workflow_id, scheme_id, selected, recommended FROM workflow_schemes WHERE workflow_id IN (51, 59)")
print("\nWORKFLOW_SCHEMES:")
for row in cur.fetchall():
    print(row)

cur.execute("""
    SELECT ws.workflow_id, gs.id, gs.scheme_name, gs.documents_required, gs.disability_required, gs.caste_criteria 
    FROM workflow_schemes ws 
    JOIN government_schemes gs ON ws.scheme_id = gs.id 
    WHERE ws.workflow_id IN (51, 59) AND ws.selected = 1
""")
print("\nSELECTED SCHEMES:")
for row in cur.fetchall():
    print(row)

cur.execute("SELECT id, workflow_id, document_type, original_filename, status FROM documents WHERE workflow_id IN (51, 59)")
print("\nDOCUMENTS:")
for row in cur.fetchall():
    print(row)
