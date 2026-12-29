# Joins several fine-tuned versions of the same model into one, weight by weight. Nothing is trained: what each version learned beyond the
# original is measured, brought to the same strength, and added together. Works tensor by tensor, so a small machine is enough.
import sys,os,json,glob,shutil,torch
from safetensors import safe_open
from safetensors.torch import save_file
base,out,method,weight=sys.argv[1],sys.argv[2],sys.argv[3],float(sys.argv[4]); experts=sys.argv[5:]
plain=lambda n:n.replace("language_model.","").replace("model.model.","model.")
def index(d):
    m={}
    for f in sorted(glob.glob(d+"/*.safetensors")):
        with safe_open(f,"pt") as s:
            for k in s.keys(): m[plain(k)]=(f,k)
    return m
I=[index(e) for e in experts]; H={}
def get(m,n):
    f,k=m[n]
    if f not in H: H[f]=safe_open(f,"pt")
    return H[f].get_tensor(k).float()
def join(b,ds):
    # one version may have moved far more than the others: all are brought to the middle strength, so nobody shouts the others down
    n=torch.stack([d.norm() for d in ds]); mid=n[n>0].median() if (n>0).any() else torch.tensor(0.)
    if mid==0: return b
    ds=[d*(mid/k).clamp(.4,2.5) if k>0 else d for d,k in zip(ds,n)]
    if method=="mean": return b+weight*torch.stack(ds).mean(0)
    # ties: only the larger changes count, and where the versions pull in different directions the majority decides
    keep=[]
    for d in ds:
        a=d.abs().flatten(); k=max(1,int(a.numel()*.5)); t=a.kthvalue(k).values if a.numel()<4_000_000 else a[torch.randint(0,a.numel(),(1_000_000,))].kthvalue(500_000).values
        keep.append(torch.where(d.abs()>=t,d,torch.zeros_like(d)))
    s=torch.stack(keep); sign=torch.sign(s.sum(0)); same=(torch.sign(s)==sign)&(s!=0)
    return b+weight*(s*same).sum(0)/same.sum(0).clamp(min=1)
os.makedirs(out,exist_ok=True); done=used=0
for f in glob.glob(base+"/*"):
    if os.path.isfile(f) and not f.endswith((".safetensors",".gguf",".bin")): shutil.copy(f,out)
for f in sorted(glob.glob(base+"/*.safetensors")):
    new={}
    with safe_open(f,"pt") as s:
        for k in s.keys():
            b=s.get_tensor(k); done+=1; n=plain(k)
            if not b.is_floating_point() or "visual" in k or "vision" in k: new[k]=b; continue # the eyes stay as they were made
            B=b.float(); ds=[]
            for m in I:
                if n in m:
                    e=get(m,n)
                    if e.shape==B.shape: ds.append(e-B)
            if len(ds)<1 or all(d.abs().max()==0 for d in ds): new[k]=b; continue
            used+=1; new[k]=join(B,ds).to(b.dtype).contiguous()
    save_file(new,os.path.join(out,os.path.basename(f)),metadata={"format":"pt"}); print(os.path.basename(f),len(new),flush=True)
json.dump({"base":base,"experts":experts,"method":method,"weight":weight},open(out+"/qiu_mix.json","w"))
print(f"joined {used} of {done} tensors from {len(experts)} versions")
