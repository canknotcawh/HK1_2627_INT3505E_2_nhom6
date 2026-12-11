"""Request-local buffers; preserve the reference operation order and float32 math."""
import cv2
import numpy as np


class CameraBuffers:
    def __init__(self, shape, model, coordinates, blur, light, mask=None):
        self.model, self.blur = model, blur
        self.region = np.s_[:shape[0], :shape[1]]
        if mask is not None:
            y, x = np.nonzero(mask)
            self.region = np.s_[y.min():y.max()+1, x.min():x.max()+1]
        self.coordinates = tuple(np.ascontiguousarray(c[self.region]) for c in coordinates)
        self.light = light[self.region]
        self.a, self.b = [np.empty(shape, np.float32) for _ in range(2)]
        self.output = np.empty(self.coordinates[0].shape, np.float32)
        self.full = np.zeros(shape, np.float32)

    def __call__(self, image):
        _, _, _, kernel, gamma, gain, offset = self.model
        low, high, blend = self.blur
        # Blur the complete input so cropped output keeps exactly the original border support.
        a = cv2.GaussianBlur(image, (0, 0), low, dst=self.a) if low else image
        cv2.GaussianBlur(image, (0, 0), high, dst=self.b)
        np.subtract(self.b, a, out=self.b)
        np.multiply(self.b, blend, out=self.b)
        np.add(a, self.b, out=self.b)
        cv2.remap(self.b, *self.coordinates, kernel, dst=self.output, borderMode=cv2.BORDER_REFLECT_101)
        np.divide(self.output, 255, out=self.output)
        np.clip(self.output, 0, 1, out=self.output)
        np.power(self.output, gamma, out=self.output)
        np.multiply(gain * 255, self.output, out=self.output)
        np.add(offset, self.output, out=self.output)
        np.clip(self.output, 0, 255, out=self.output)
        np.multiply(self.light[..., 0], self.output, out=self.output)
        np.add(self.output, self.light[..., 1], out=self.output)
        np.clip(self.output, 0, 255, out=self.output)
        self.full[self.region] = self.output
        # Pixels outside this mask's bounding box never enter the detector's sums.
        return self.full  # Borrowed until the next call; callers retain baseline via copy().


class TemplateBuffers:
    def __init__(self, base, reference, texture, amplitude):
        self.base = base[..., :3].astype(np.int16)
        self.reference, self.texture, self.amplitude = reference, texture, amplitude
        self.residual = np.empty(reference.shape, np.int16)
        self.rgb = np.empty(self.base.shape, np.int16)
        self.pixels = np.empty(self.base.shape, np.uint8)
        self.colors = np.empty(self.base.shape, np.float32)
        self.output = np.empty(reference.shape, np.float32)

    def __call__(self, mark):
        # mark is freshly generated per candidate; only this private array is consumed.
        np.multiply(mark, self.texture, out=mark)
        np.add(mark, 0, out=mark)
        np.multiply(self.amplitude, mark, out=mark)
        np.add(self.reference, mark, out=mark)
        np.clip(mark, 0, 255, out=mark)
        np.rint(mark, out=mark)
        np.subtract(mark, self.reference, out=mark)
        np.rint(mark, out=mark)
        np.copyto(self.residual, mark, casting='unsafe')
        np.add(self.base, self.residual[..., None], out=self.rgb)
        np.clip(self.rgb, 0, 255, out=self.rgb)
        np.copyto(self.pixels, self.rgb, casting='unsafe')
        np.copyto(self.colors, self.pixels)
        np.matmul(self.colors, np.float32([.114, .587, .299]), out=self.output)
        return self.output
