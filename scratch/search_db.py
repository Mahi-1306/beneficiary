import mysql.connector

conn = mysql.connector.connect(host='localhost', port=3306, user='root', password='root', database='beneficiary_system_v2')
cur = conn.cursor()
cur.execute('SHOW TABLES')
tables = [r[0] for r in cur.fetchall()]
for t in tables:
    cur.execute(f'DESCRIBE `{t}`')
    cols = [r[0] for r in cur.fetchall() if 'char' in r[1].lower() or 'text' in r[1].lower() or 'json' in r[1].lower()]
    for c in cols:
        try:
            cur.execute(f'SELECT `{c}` FROM `{t}` WHERE `{c}` LIKE %s LIMIT 5', ('%demo eligibility%',))
            rows = cur.fetchall()
            if rows:
                print(f'FOUND in {t}.{c}:', rows)
        except Exception as e:
            pass
conn.close()
