package com.archmoba.robotruntime;
import java.util.Arrays;
public final class TensorContractTest {
    private static void check(boolean b,String name){if(!b)throw new AssertionError(name);}
    public static void main(String[] args){
        check(TensorContract.count(new long[]{1,3,256,256},TensorContract.MAX_INPUT)==196608,"image size");
        check(TensorContract.count(new long[]{16384,16384},TensorContract.MAX_INPUT)==-1,"overflow");
        check(TensorContract.count(new long[]{0,3},100)==-1,"zero");
        check(TensorContract.count(new long[]{-1},100)==-1,"negative");
        check(TensorContract.count(new long[]{1,1,1,1,1},100)==-1,"rank");
        check(TensorContract.matches(new long[]{-1,3,64,64},new long[]{1,3,64,64}),"dynamic");
        check(!TensorContract.matches(new long[]{1,3,64,64},new long[]{1,3,128,128}),"different shape");
        check(!TensorContract.matches(new long[]{1,3},new long[]{1,3,1}),"rank mismatch");
        check(Arrays.equals(TensorContract.rgb(new long[]{1,3,64,128},false),new int[]{128,64}),"NCHW");
        check(Arrays.equals(TensorContract.rgb(new long[]{1,64,128,3},true),new int[]{128,64}),"NHWC");
        check(TensorContract.rgb(new long[]{1,64,128,3},false)==null,"layout");
        check(TensorContract.rgb(new long[]{2,3,64,64},false)==null,"batch");
        check(TensorContract.rgb(new long[]{1,3,512,512},false)==null,"large image");
        check(TensorContract.rgb(new long[]{1,3,4,4},false)==null,"small image");
        System.out.println("TensorContract: 14 checks passed");
    }
}
