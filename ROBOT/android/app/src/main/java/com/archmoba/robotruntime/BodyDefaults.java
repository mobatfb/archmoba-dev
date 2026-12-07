package com.archmoba.robotruntime;
import java.util.Arrays;
final class BodyDefaults {
    static final String[] KEYS={"sensors","haptic","speech","notifications","location","torch","journal"};
    static boolean enabled(String key,Boolean saved){
        if(!Arrays.asList(KEYS).contains(key))return false;
        return saved==null||saved;
    }
}
