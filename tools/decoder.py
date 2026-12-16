"""Specialize the pinned Marian decoder for Flow's batch-one greedy decoding."""
from onnx import TensorProto as T, checker, helper, load, save, numpy_helper
import numpy as np
import gzip, struct
import onnxruntime as ort
from tempfile import TemporaryDirectory
from pathlib import Path

def decoder(src):
    model=load(src)
    g=model.graph
    weights={i.name:numpy_helper.to_array(i) for i in g.initializer}
    q='model.shared.weight_quantized'
    qt='model.shared.weight_transposed_quantized'
    scale='model.shared.weight_scale'
    zp='model.shared.weight_zero_point'
    bias='final_logits_bias'
    assert model.opset_import[0].version==11 and g.output[0].name=='logits'
    assert weights[q].shape==(65001,512) and weights[q].dtype==np.uint8
    # Guard the bound below when upgrading the pinned model.
    for rows in np.array_split(weights[q],64):
        w=(rows.astype(np.float32)-weights[zp])*weights[scale]
        assert np.linalg.norm(w,axis=1).max() < 2.01
    # Store one transposed copy. The encoder will borrow this exact byte range.
    table=np.ascontiguousarray(weights[q].T)
    g.initializer.remove(next(i for i in g.initializer if i.name==q))
    g.initializer.append(numpy_helper.from_array(table,qt))
    nodes=list(g.node)
    del g.node[:]
    def op(kind, inputs, output, **attrs):
        outs=output.split()
        g.node.append(helper.make_node(kind,inputs,outs,name='Flow/'+outs[0],**attrs))
    def const(name,values,dtype=T.INT64):
        g.initializer.append(helper.make_tensor(name,dtype,[len(values)],values))
    for name,values in [('last',[-1]),('two',[2]),('end',[65000]),('axis',[1]),('zero',[0]),('one',[1])]:
        const(name,values)
    for node in nodes:
        if node.output[0]=='/lm_head/MatMul_output_0':
            assert node.op_type=='MatMul'
            op('Gather',[node.input[0],'last'],'hidden3',axis=1)
        elif q in node.input and node.op_type=='Gather':
            op('Gather',[qt,node.input[1]],'columns',axis=1)
            op('Transpose',['columns'],node.output[0],perm=[1,2,0])
        elif node.output[0] not in (qt,'model.shared.weight_transposed','logits'):
            g.node.append(node)

    # Rank with an unsigned integer product, then rescore every possible
    # winner in FP32. This avoids expanding the entire 65k x 512 table.
    op('Squeeze',['hidden3'],'hidden',axes=[1])
    # Use one matrix read for both signed magnitudes by centering the two
    # activation rows at 128. A second row quantizes the rounding residual.
    const('qmax',[127],T.FLOAT)
    const('minval',[1e-18],T.FLOAT)
    def quantize(value,out,step):
        op('Abs',[value],value+'_abs')
        op('ReduceMax',[value+'_abs'],value+'_max',axes=[1],keepdims=0)
        op('Div',[value+'_max','qmax'],value+'_step')
        op('Max',[value+'_step','minval'],step)
        op('QuantizeLinear',[value,step,zp],out)
        op('DequantizeLinear',[out,step,zp],out+'_dq')
    assert int(weights[zp])==128
    quantize('hidden','x','step')
    op('Sub',['hidden','x_dq'],'residual')
    quantize('residual','y','step2')
    op('Concat',['x','y'],'features',axis=0)
    op('MatMulInteger',['features',qt,zp,zp],'dots')
    op('Cast',['dots'],'dotf',to=T.FLOAT)
    op('Concat',['step','step2'],'steps',axis=0)
    op('Mul',['steps',scale],'factors')
    op('MatMul',['factors','dotf'],'estimate1')
    op('Unsqueeze',['estimate1'],'estimate',axes=[0])
    op('Add',['estimate',bias],'all_scores')
    op('Slice',['all_scores','two','end','axis'],'valid')
    op('ReduceMax',['valid'],'best',axes=[1],keepdims=1)

    # Cauchy-Schwarz: |dot(w, x - dq(x))| <= 2.01 * ||x - dq(x)||.
    # Allow errors on both scores, plus slack for floating point accumulation.
    op('Sub',['residual','y_dq'],'err')
    op('ReduceL2',['err'],'norm',axes=[1],keepdims=1)
    const('margin',[4.1],T.FLOAT)
    const('slack',[0.02],T.FLOAT)
    op('Mul',['norm','margin'],'bound')
    op('Add',['bound','slack'],'limit')
    op('Sub',['best','limit'],'threshold')
    op('Greater',['valid','threshold'],'keep')
    op('NonZero',['keep'],'coords')
    op('Gather',['coords','one'],'cols',axis=0)
    op('Squeeze',['cols'],'indices',axes=[0])
    op('Add',['indices','two'],'candidates')
    # EOS is not allowed as the first token. Include it separately.
    op('Concat',['zero','candidates'],'pool',axis=0)
    op('Gather',[qt,'pool'],'shortlist',axis=1)
    op('Transpose',['shortlist'],'rows',perm=[1,0])
    op('DequantizeLinear',['rows',scale,zp],'embeddings')
    op('Gemm',['hidden','embeddings'],'raw',transB=1)
    op('Gather',[bias,'pool'],'bias',axis=1)
    op('Add',['raw','bias'],'scores')
    op('Slice',['scores','one','end','axis'],'initial')
    for inp,choices,name in [('initial','candidates','first'),('scores','pool','later')]:
        op('ArgMax',[inp],name+'_idx',axis=1,keepdims=1)
        op('Gather',[choices,name+'_idx'],name,axis=0)
    op('Concat',['first','later'],'ids',axis=1)
    del g.output[:]
    g.output.append(helper.make_tensor_value_info('ids',T.INT64,[1,2]))
    checker.check_model(model)
    return model,table


def encoder(src,table):
    model=load(src)
    g=model.graph
    q='embed_tokens.weight_quantized'
    a=next(i for i in g.initializer if i.name==q)
    if not np.array_equal(numpy_helper.to_array(a).T,table):
        raise ValueError("encoder and decoder embeddings differ")
    g.initializer.remove(a)
    g.input.append(helper.make_tensor_value_info('matrix',T.UINT8,list(table.shape)))
    nodes=list(g.node)
    del g.node[:]
    for node in nodes:
        if q in node.input:
            assert node.op_type=='Gather'
            g.node.append(helper.make_node('Gather',['matrix',node.input[1]],['columns'],axis=1))
            g.node.append(helper.make_node('Transpose',['columns'],[node.output[0]],perm=[1,2,0]))
        else:
            g.node.append(node)
    checker.check_model(model)
    return model


def pack(model,path,table=None):
    # Extended CPU graph fusions only. Avoid host-specific layout optimizations.
    with TemporaryDirectory() as tmp:
        source=Path(tmp)/'input.onnx'
        save(model,source)
        target=Path(tmp)/'model.ort'
        options=ort.SessionOptions()
        options.intra_op_num_threads=2
        options.graph_optimization_level=ort.GraphOptimizationLevel.ORT_ENABLE_EXTENDED
        options.optimized_model_filepath=str(target)
        options.add_session_config_entry('session.save_model_format','ORT')
        ort.InferenceSession(str(source),options,providers=['CPUExecutionProvider'])
        data=target.read_bytes()
    offset=-1
    if table is not None:
        raw=table.tobytes()
        offset=data.index(raw)
        if offset%4 or data.count(raw)!=1:
            raise ValueError("expected a single aligned embedding table")
    with path.open('wb') as f:
        f.write(struct.pack('>ii',len(data),offset))
        with gzip.GzipFile(fileobj=f,mode='wb',filename='',mtime=0,compresslevel=6) as stream:
            stream.write(data)


def prepare(enc,dec,directory):
    model,table=decoder(dec)
    pack(model,directory/'decoder.flow',table)
    pack(encoder(enc,table),directory/'encoder.flow')
