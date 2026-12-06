import unittest
import numpy as np
from engine.production import vocal_balance as b

class VocalBalanceTests(unittest.TestCase):
    def setUp(self):
        self.rate=16000
        t=np.arange(4*self.rate)/self.rate
        self.beat=.12*np.sin(2*np.pi*900*t)
        self.p=b.policy("spoken_or_rap")
    def test_dominance_is_corrected_and_penalized(self):
        voice=self.beat*10**(3/20)
        before=b.metrics(voice,self.beat,self.rate)
        self.assertAlmostEqual(before["overall_db"],3,places=4)
        cut=b.correction(before,self.p)
        self.assertLess(cut,-2)
        after=b.metrics(voice*10**(cut/20),self.beat,self.rate)
        self.assertLessEqual(after["overall_db"],.6)
        self.assertLess(b.penalty(after,self.p),b.penalty(before,self.p))
    def test_quiet_voice_not_cut(self):
        m=b.metrics(self.beat*.4,self.beat,self.rate)
        self.assertEqual(b.correction(m,self.p),0)
    def test_acapella_and_silent_passages_excluded(self):
        voice=self.beat.copy(); beat=self.beat.copy()
        beat[:self.rate]=0;voice[2*self.rate:3*self.rate]=0
        m=b.metrics(voice,beat,self.rate)
        self.assertAlmostEqual(m["overall_db"],0,places=6)
        self.assertEqual(m["active_windows"],4)
        self.assertEqual(b.metrics(voice,np.zeros_like(beat),self.rate)["status"],"insufficient_overlap")
    def test_presence_penalty_bounded(self):
        m={"status":"measured","overall_db":0.,"median_db":0.,"p90_db":0.,"presence_db":12.}
        self.assertGreater(b.penalty(m,self.p),0.)
        self.assertLess(b.correction(m,self.p),0.)
        self.assertGreaterEqual(b.correction(m,self.p),-1.5)
    def test_stereo_phase_no_cancellation(self):
        x=np.column_stack([self.beat,-self.beat])
        m=b.metrics(x,x,self.rate)
        self.assertAlmostEqual(m["overall_db"],0,places=6)
        self.assertAlmostEqual(m["presence_db"],0,places=6)

if __name__=="__main__": unittest.main()
