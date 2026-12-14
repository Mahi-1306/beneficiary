import mysql.connector

conn = mysql.connector.connect(host='localhost', user='root', password='root', database='beneficiary_system_v2')
cur = conn.cursor(dictionary=True)

cur.execute("SELECT id, scheme_name, documents_required, disability_required FROM government_schemes WHERE id IN (3132, 3278, 3771, 3926, 4125)")
for row in cur.fetchall():
    print(f"ID: {row['id']} | Name: {row['scheme_name']} | Docs: {row['documents_required']} | DisReq: {row['disability_required']}")
