package com.archmoba.robotruntime;
public final class FloatingPositionTest {
 private static void check(boolean b){if(!b)throw new AssertionError("Floating position");}
 public static void main(String[] args){
  check(FloatingPosition.clamp(-10,0,400)==0);
  check(FloatingPosition.clamp(700,0,400)==400);
  check(FloatingPosition.pixel(.75f,400)==300);
  check(FloatingPosition.pixel(.75f,800)==600);
  check(FloatingPosition.pixel(Float.NaN,100)==50);
  check(FloatingPosition.fraction(300,400)==.75f);
  check(FloatingPosition.fraction(10,0)==0f);
  check(!FloatingPosition.moved(2,2,8));
  check(FloatingPosition.moved(6,6,8));
  System.out.println("Floating face: drag threshold, screen bounds and relative position passed");
 }
}
