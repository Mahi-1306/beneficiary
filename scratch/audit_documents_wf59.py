import mysql.connector
import json

conn = mysql.connector.connect(host='localhost', user='root', password='root', database='beneficiary_system_v2')
cursor = conn.cursor(dictionary=True)
cursor.execute('SELECT id, file_name, file_size, beneficiary_json, status FROM documents WHERE workflow_id = 59 ORDER BY id')
for row in cursor.fetchall():
    bjson = json.loads(row['beneficiary_json']) if row['beneficiary_json'] else {}
    print(f"ID: {row['id']} | File: {row['file_name']} ({row['file_size']} bytes) | Status: {row['status']}")
    print(f"  Classification: {bjson.get('availableDocuments')} | Name: {bjson.get('fullName')} | Income: {bjson.get('annualIncome')} | Student: {bjson.get('student')}")
