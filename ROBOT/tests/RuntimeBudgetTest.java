package com.archmoba.robotruntime;
public final class RuntimeBudgetTest {
    private static void check(boolean b,String name){if(!b)throw new AssertionError(name);}
    public static void main(String[] args){
        check(RuntimeBudget.energyBlocked(false,15,300,false),"low battery");
        check(RuntimeBudget.energyBlocked(true,19,300,false),"battery hysteresis");
        check(!RuntimeBudget.energyBlocked(true,20,300,false),"battery recovery");
        check(RuntimeBudget.energyBlocked(false,90,450,true),"temperature override");
        check(RuntimeBudget.energyBlocked(true,90,420,true),"temperature hysteresis");
        check(!RuntimeBudget.energyBlocked(true,90,419,true),"temperature recovery");
        long free=128L*1024*1024;
        check(RuntimeBudget.heavyBlocked(false,false,false,80,100,free,0),"heap high");
        check(RuntimeBudget.heavyBlocked(true,false,false,70,100,free,0),"heap hysteresis");
        check(!RuntimeBudget.heavyBlocked(true,false,false,60,100,free,0),"heap recovery");
        check(RuntimeBudget.heavyBlocked(false,false,true,10,100,free,0),"system RAM");
        check(RuntimeBudget.heavyBlocked(false,false,false,10,100,1,0),"storage");
        check(RuntimeBudget.heavyBlocked(false,false,false,10,100,free,4),"thermal");
        check(RuntimeBudget.interval(false,true,true,true,true)==12000,"paused");
        check(RuntimeBudget.interval(true,true,false,false,false)==6000,"idle");
        check(RuntimeBudget.interval(true,true,false,true,false)==3000,"event");
        check(RuntimeBudget.interval(true,true,false,false,true)==3000,"task");
        check(!RuntimeBudget.recent(1000,0,5000)&&!RuntimeBudget.recent(1000,2000,5000),"invalid timestamps");
        check(RuntimeBudget.recent(1000,500,500),"TTL boundary");
        check(RuntimeBudget.failureDelay(1)==60000&&RuntimeBudget.failureDelay(6)==1800000,"retry cap");
        System.out.println("RuntimeBudget: 20 checks passed");
    }
}
