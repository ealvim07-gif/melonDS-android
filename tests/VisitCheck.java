import me.magnum.melonds.WfcVisit;
import java.nio.file.*;
import java.util.*;
public class VisitCheck {
    static void fails(Runnable op) {
        try { op.run(); throw new AssertionError(); } catch(IllegalArgumentException ok){}
    }
    public static void main(String[] args)throws Exception{
        for(int i=0;i<32;i++){
            byte[] raw=Files.readAllBytes(Paths.get(args[0],"party"+i));
            WfcVisit v=new WfcVisit(raw);
            assert v.choices().length==1 && v.choices()[0].contains("Sky");
            fails(()->v.deliver(raw,-1)); fails(()->v.deliver(raw,6));
            for(int j=0;j<6;j++){
                final int index=j;
                byte[] copy=v.deliver(raw,j);
                assert !Arrays.equals(copy,raw);
                fails(()->v.deliver(copy,index));
                fails(()->new WfcVisit(copy).deliver(copy,index));
            }
        }
        System.out.println("Bridge OK: 192 round trips, stale data, invalid rewards, duplicates");
    }
}
