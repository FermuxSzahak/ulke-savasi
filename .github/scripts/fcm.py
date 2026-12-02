import json, os, urllib.request
import google.auth.transport.requests as tr
from google.oauth2 import service_account

sa = json.loads(os.environ["FCM_KEY"])
cred = service_account.Credentials.from_service_account_info(
    sa, scopes=["https://www.googleapis.com/auth/firebase.messaging"])
cred.refresh(tr.Request())
v = str(json.load(open("surum.json"))["surum"])
body = {"message": {"topic": "guncelleme", "data": {"surum": v}, "android": {"priority": "HIGH"}}}
req = urllib.request.Request(
    "https://fcm.googleapis.com/v1/projects/%s/messages:send" % sa["project_id"],
    data=json.dumps(body).encode(),
    headers={"Authorization": "Bearer " + cred.token, "Content-Type": "application/json"})
print(urllib.request.urlopen(req, timeout=30).read().decode())
