import mysql.connector, json
conn = mysql.connector.connect(host='localhost', port=3306, user='root', password='root', database='beneficiary_system_v2')
cur = conn.cursor(dictionary=True)
cur.execute('SELECT id, file_name, processed_documents_json FROM documents WHERE id IN (90, 93)')
for r in cur.fetchall():
    print(f"=== DOC {r['id']} ({r['file_name']}) ===")
    pj = json.loads(r['processed_documents_json'])
    print(pj.get('rawText', ''))
conn.close()
