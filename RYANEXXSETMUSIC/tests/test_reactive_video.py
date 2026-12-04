import unittest
import numpy as np
from engine.video.reactive import analyze, draw_bars, Spectrum

class ReactiveVideoTests(unittest.TestCase):
    def test_silence(self):
        a = analyze(np.zeros(48000))
        self.assertEqual(a.shape,(30,72))
        self.assertEqual(float(a.max()),0)
        self.assertIsNone(draw_bars(a[0]).getbbox())

    def test_frequency_time_and_stereo_phase(self):
        rate=48000
        t=np.arange(4*rate)/rate
        x=np.zeros_like(t)
        x[rate:2*rate]=.6*np.sin(2*np.pi*70*t[rate:2*rate])
        x[2*rate:3*rate]=.6*np.sin(2*np.pi*4000*t[2*rate:3*rate])
        a=analyze(x,rate)
        edges=np.geomspace(25,18000,73)
        f=np.sqrt(edges[:-1]*edges[1:])
        self.assertLess(abs(f[a[45].argmax()]-70),15)
        self.assertLess(abs(f[a[75].argmax()]-4000),500)
        self.assertGreater(a[45].max(),.7)
        self.assertGreater(a[75].max(),.4)
        self.assertEqual(float(a[:25].max()),0)
        self.assertLess(a[-1].max(),.001)
        np.testing.assert_allclose(analyze(np.stack([x,-x],axis=1),rate),a,atol=1e-6)

    def test_dynamics_configuration(self):
        with self.assertRaises(ValueError):
            analyze(np.ones(4800),cfg=Spectrum(attack_ms=0))

if __name__=='__main__': unittest.main()
