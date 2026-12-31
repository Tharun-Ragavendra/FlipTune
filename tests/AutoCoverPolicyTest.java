package com.fliptune.player;

final class AutoCoverPolicyTest {
    private static int count;
    private static void expect(AutoCoverPolicy.Action expected, AutoCoverPolicy.Action actual) {
        count++;if(expected!=actual)throw new AssertionError("step "+count+": expected "+expected+" but was "+actual);
    }
    public static void main(String[] args) {
        var policy=new AutoCoverPolicy();
        var none=AutoCoverPolicy.Action.NONE;var show=AutoCoverPolicy.Action.SHOW;var hide=AutoCoverPolicy.Action.HIDE;
        expect(none,policy.evaluate(false,false,false)); // sleeping, no media
        expect(none,policy.evaluate(true,false,false)); // awake, no media
        expect(none,policy.evaluate(true,true,false)); // paused before playback
        expect(show,policy.evaluate(true,true,true)); // starts without manual activation
        expect(none,policy.evaluate(true,true,true)); // no duplicate overlay
        expect(none,policy.evaluate(true,true,false)); // keep controls on pause
        expect(none,policy.evaluate(true,true,true));
        policy.dismiss();
        expect(none,policy.evaluate(true,true,true)); // respect explicit close
        expect(none,policy.evaluate(true,true,false));
        expect(show,policy.evaluate(true,true,true)); // new play reopens
        expect(hide,policy.evaluate(false,true,true)); // display sleeping
        expect(none,policy.evaluate(false,true,true)); // never wakes panel
        expect(show,policy.evaluate(true,true,true)); // next cover wake
        expect(hide,policy.evaluate(true,false,false)); // session removed
        expect(show,policy.evaluate(true,true,true)); // new session
        policy.dismiss();
        expect(hide,policy.evaluate(false,true,true)); // close + sleep
        expect(show,policy.evaluate(true,true,true));
        System.out.println(count+" auto-cover transition checks passed");
    }
}
