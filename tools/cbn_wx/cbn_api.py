#!/usr/bin/env python3
# 广电小程序接口客户端（wx.10099.com.cn/contact-web/api）
# 逆向自微信小程序包：RSA(公钥见下)+md5签名(Access头)、v=w0050、timestamp
import json,time,hashlib,base64,urllib.request,urllib.parse,sys
from Crypto.PublicKey import RSA
from Crypto.Cipher import PKCS1_v1_5

BASE='https://wx.10099.com.cn/contact-web/api'
CHANNEL='cd_20220516_173041'   # WEAPP channelId
PUB="MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA4QJmWsYFtBbd/yoySbBAy7pBbfrgHr2SGSOGoBukd65IUqQ9uWhvzCN9r0nWESIXWW6FR2A5adHUFFeETucXGjU61BZxbLLf0ARL4F1NkkFMUF/D3GMY401+6TK8jVMxy4vLb6EKzlyZaI8jKBJ9jh0HMli6U7JHydsXstGRUnyx8Mu11bJ3+ZMUcKe51Zi+85Ez756EdZhGTXSY7pUAvh8/0Fea6mtsOs9OLMHbGMKAOE0alN1QdfqE3QMKgB58MVwlPY7uljelSocjNxCIS58CLvu1iWFrLvsCp8t3DavyA1OD/PPcXRrNLYZgzG5304/LAqfurOpU35AaB5tOnwIDAQAB"
KEY=RSA.import_key(base64.b64decode(PUB))
UNENC=('/insert','/getChannelInfo')

def _dstr(d, nested=False):
    if not isinstance(d, dict): return ''
    out=[]
    for k in sorted(d.keys()):
        v=d[k]
        if isinstance(v, dict) and not nested:
            out.append(k+'='+_dstr(v, True))
        elif v not in (None,'') and not isinstance(v,(dict,list)):
            out.append(k+'='+str(v))
    return '&'.join(out)

def post(path, params, session=None, timeout=20):
    p=dict(params); p['timestamp']=int(time.time()*1000); p['v']='w0050'
    access=hashlib.md5(_dstr(p).encode()).hexdigest()
    h={'content-type':'application/json','User-Agent':'Mozilla/5.0 MicroMessenger/8.0.50 miniProgram','Access':access}
    if session: h['Session']=session
    if any(x in path for x in UNENC):
        body=p
    else:
        q=urllib.parse.quote(json.dumps(p,separators=(',',':'),ensure_ascii=False),safe="!'()*-._~")
        c=PKCS1_v1_5.new(KEY)
        body={'data':base64.b64encode(c.encrypt(q.encode())).decode()}
    req=urllib.request.Request(BASE+path,data=json.dumps(body).encode(),headers=h,method='POST')
    return json.loads(urllib.request.urlopen(req,timeout=timeout).read().decode())

if __name__=='__main__':
    cmd=sys.argv[1] if len(sys.argv)>1 else ''
    if cmd=='send' and len(sys.argv)>2:
        print(post('/login/getVerifyCode',{'recieveNum':sys.argv[2],'channelId':CHANNEL,'type':'1'}))
    elif cmd=='login' and len(sys.argv)>3:
        r=post('/login/gwLogin',{'loginPhone':sys.argv[2],'loginPassWord':sys.argv[3],'channelId':CHANNEL,'loginType':'1','channelType':'1'})
        print(r)
    elif cmd=='query' and len(sys.argv)>2:
        print(post('/busi/qryUserInfo',{'channelId':CHANNEL,'sessionId':sys.argv[2]},session=sys.argv[2]))
