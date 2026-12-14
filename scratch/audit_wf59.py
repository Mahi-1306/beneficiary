import mysql.connector
import json

conn = mysql.connector.connect(host='localhost', port=3306, user='root', password='root', database='beneficiary_system_v2')
cur = conn.cursor(dictionary=True)

cur.execute('SELECT id, raw_need, intent_json, status, created_at, updated_at FROM beneficiary_workflows WHERE id = 59')
wf = cur.fetchone()
print('=== WORKFLOW 59 ===')
print('raw_need:', wf['raw_need'])
print('intent_json:', wf['intent_json'])
print('status:', wf['status'])

cur.execute('SELECT * FROM documents WHERE workflow_id = 59 ORDER BY id ASC')
docs = cur.fetchall()
print(f'\n=== DOCUMENTS ({len(docs)}) ===')
for d in docs:
    print('----------------------------------------------------')
    print('ID:', d['id'])
    print('file_name:', d['file_name'])
    print('file_size:', d['file_size'])
    print('file_type:', d['file_type'])
    print('status:', d['status'])
    print('upload_time:', d['upload_time'])
    print('beneficiary_json:', d['beneficiary_json'])
    p_json = d['processed_documents_json']
    if p_json:
        try:
            pj = json.loads(p_json)
            print('processed_documents_json keys:', list(pj.keys()))
            if 'extractedText' in pj:
                print('extractedText snippet:', repr(pj['extractedText'][:300]))
            elif 'rawText' in pj:
                print('rawText snippet:', repr(pj['rawText'][:300]))
        except Exception as e:
            print('p_json raw snippet:', repr(p_json[:300]))

cur.execute('SELECT ws.*, gs.scheme_name, gs.income_max, gs.official_link, gs.application_url FROM workflow_schemes ws JOIN government_schemes gs ON ws.scheme_id = gs.id WHERE ws.workflow_id = 59')
schemes = cur.fetchall()
print('\n=== WORKFLOW SCHEMES ===')
for s in schemes:
    print(f'Scheme ID: {s["scheme_id"]}, Selected: {s["selected"]}, Recommended: {s["recommended"]}, Name: {s["scheme_name"][:60]}...')

conn.close()
