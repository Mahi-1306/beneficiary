import json
import urllib.request

def test_endpoint(title, url, method="GET", data=None):
    print(f"\n==================== {title} ====================")
    req = urllib.request.Request(url, method=method)
    if data:
        req.data = json.dumps(data).encode("utf-8")
        req.add_header("Content-Type", "application/json")
    try:
        with urllib.request.urlopen(req) as resp:
            status = resp.status
            content = resp.read().decode("utf-8")
            print(f"HTTP Status: {status}")
            try:
                parsed = json.loads(content)
                print(json.dumps(parsed, indent=2))
            except:
                print(content[:300])
    except urllib.error.HTTPError as e:
        print(f"HTTP Error {e.code}: {e.read().decode('utf-8')}")
    except Exception as e:
        print(f"Error: {e}")

test_endpoint("1. Frontend Status (Port 8443)", "http://localhost:8443/")
test_endpoint("2. Workflow 59 Requirements", "http://localhost:8080/api/workflows/59/requirements")
test_endpoint("3. Workflow 59 Details", "http://localhost:8080/api/workflows/59")
test_endpoint("4. Workflow 59 Profile", "http://localhost:8080/api/workflows/59/profile")
test_endpoint("5. Workflow 59 Eligibility Evaluation", "http://localhost:8080/api/workflows/59/eligibility/evaluate", method="POST")
