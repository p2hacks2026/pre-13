import cv2
import numpy as np

def inferPicture(img_bytes: bytes) -> str:
    buf = np.frombuffer(img_bytes, dtype=np.uint8)
    img = cv2.imdecode(buf, cv2.IMREAD_COLOR)
    try:
        width, height, channel = img.shape
        return f'width: {width}, height: {height}'
    except TypeError:
        return "no way..."