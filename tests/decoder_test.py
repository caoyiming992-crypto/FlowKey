"""Compare both possible greedy IDs with the untouched model on synthetic states."""
import numpy as np
import gzip
from pathlib import Path
import onnxruntime as ort

opt=ort.SessionOptions()
opt.intra_op_num_threads=2
opt.inter_op_num_threads=1
opt.enable_cpu_mem_arena=False
opt.add_session_config_entry("session.intra_op.allow_spinning","0")
ref=ort.InferenceSession("cache/mt/decoder_model_quantized.onnx",opt,providers=["CPUExecutionProvider"])
fast=ort.InferenceSession(gzip.decompress(Path("build/assets/decoder.flow").read_bytes()[8:]),opt,providers=["CPUExecutionProvider"])
rng=np.random.default_rng(421)
for test in range(48):
    length=[1,2,4,8,16,32,48,64][test%8]
    n=1+int(rng.integers(48))
    ids=rng.integers(0,65001,(1,length),dtype=np.int64)
    ids[0,0]=65000
    args=dict(input_ids=ids,encoder_attention_mask=np.ones((1,n),dtype=np.int64),
              encoder_hidden_states=rng.standard_normal((1,n,512),dtype=np.float32)*[0.1,1,8][test%3])
    logits=ref.run(["logits"],args)[0][0,-1]
    word=int(logits[2:65000].argmax())+2
    wanted=[word,word if logits[word]>logits[0] else 0]
    got=fast.run(["ids"],args)[0][0].tolist()
    assert got==wanted, (test,wanted,got)
print("48 decoder states matched for both initial and subsequent token selection")
