"""Qobiq uchun o'rinbosar fayllar: bo'sh "ko'z" modeli, soxta miya, bo'sh xotira."""
import os, sys, zipfile
import numpy as np, onnx
from onnx import TensorProto as T, helper as h, numpy_helper as nh
A = sys.argv[1]; os.makedirs(A, exist_ok=True)
o = np.zeros((1, 14, 5040), np.float32); o[0, :4, 7] = (320, 200, 60, 80); o[0, 5, 7] = .9
g = h.make_graph([h.make_node("Cast", ["rasm"], ["a"], to=T.FLOAT), h.make_node("ReduceMax", ["a"], ["b"], keepdims=0), h.make_node("Mul", ["b", "nol"], ["c"]), h.make_node("Add", ["c", "o"], ["output0"])], "qobiq",
    [h.make_tensor_value_info("rasm", T.UINT8, [1, 450, 800, 4])], [h.make_tensor_value_info("output0", T.FLOAT, [1, 14, 5040])], [nh.from_array(o, "o"), nh.from_array(np.float32(0), "nol")])
onnx.save(h.make_model(g, opset_imports=[h.make_opsetid("", 17)], ir_version=8), os.path.join(A, "koz.onnx"))
with zipfile.ZipFile(os.path.join(A, "miya.zip"), "w", zipfile.ZIP_DEFLATED) as z: z.write(os.path.join(os.path.dirname(os.path.abspath(__file__)), "miya", "telefon.py"), "telefon.py")
open(os.path.join(A, "xotira.json"), "w").write("[]")
import cv2
cv2.imwrite(os.path.join(A, "sinov.png"), np.full((450, 800, 3), 90, np.uint8))
