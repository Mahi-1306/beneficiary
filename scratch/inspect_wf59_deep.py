import mysql.connector
import json

db = mysql.connector.connect(
    host="localhost",
    user="root",
    password="root",
    database="beneficiary_system_v2"
)
cursor = db.cursor(dictionary=True)

cursor.execute("SELECT * FROM beneficiary_workflows WHERE id = 59")
wf = cursor.fetchone()
print("=== WORKFLOW 59 ===")
print("ID:", wf['id'])
print("Raw Need:", wf['raw_need'])
print("Intent JSON:", wf['intent_json'])
print("Status:", wf['status'])

cursor.execute("SELECT id, file_name, file_size, file_type, status, beneficiary_json, processed_documents_json FROM documents WHERE workflow_id = 59 ORDER BY upload_time ASC")
docs = cursor.fetchall()
print(f"\n=== DOCUMENTS ({len(docs)}) ===")
for d in docs:
    print(f"\n--- Doc ID: {d['id']} ---")
    print("File Name:", d['file_name'])
    print("File Size:", d['file_size'])
    print("File Type:", d['file_type'])
    print("Status:", d['status'])
    print("Beneficiary JSON:", d['beneficiary_json'])
    raw_ocr = d['processed_documents_json']
    if raw_ocr:
        print("Raw OCR preview (first 400 chars):")
        print(raw_ocr[:400])
        print("...")
        print("Raw OCR length:", len(raw_ocr))
        lines = [l.strip() for l in raw_ocr.splitlines() if any(k in l.lower() for k in ["tamil", "state", "chennai", "address", "residence", "certificate", "school", "board", "candidate"])]
        print("Relevant OCR lines:", lines[:15])

cursor.close()
db.close()
