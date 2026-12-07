package com.archmoba.robotruntime;
public final class BodyDefaultsTest {
    public static void main(String[] args){
        for(String key:BodyDefaults.KEYS){
            if(!BodyDefaults.enabled(key,null))throw new AssertionError("default off: "+key);
            if(BodyDefaults.enabled(key,false))throw new AssertionError("explicit opt-out ignored: "+key);
            if(!BodyDefaults.enabled(key,true))throw new AssertionError("explicit enabled ignored: "+key);
        }
        if(BodyDefaults.enabled("unknown",null)||BodyDefaults.enabled("unknown",true))throw new AssertionError("unknown capability");
        System.out.println("All seven body capabilities default on; explicit opt-outs respected");
    }
}
