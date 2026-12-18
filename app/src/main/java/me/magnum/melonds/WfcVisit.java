package me.magnum.melonds;

import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;

// Local P1 bridge. Only a display label and an ephemeral ticket cross the app boundary.
public final class WfcVisit {
    private final byte[] snapshot;
    private final ArrayList<String> team = new ArrayList<>();
    private static final int TABLE=0x25f00, FOREST=0x22a00;
    private static final int[] species={331,37,147,129,207,333}, moves={71,46,86,150,28,64};
    private static void check(boolean valid,String why){if(!valid)throw new IllegalArgumentException(why);}
    private static int word(byte[] a,int i){return (a[i]&255)+256*(a[i+1]&255);}
    private static void put(byte[] a,int i,int value){a[i]=(byte)value;a[i+1]=(byte)(value>>8);}
    private static int crc(byte[] data,int start,int size){
        int v=65535;
        for(int i=start;i<start+size;i++){
            v^=(data[i]&255)<<8;
            for(int k=0;k<8;k++)v=((v<<1)^((v&32768)!=0?4129:0))&65535;
        }
        return v;
    }
    private static void stream(byte[] data,int p,int end,int x){
        for(;p<end;p+=2){
            x=x*0x41c64e6d+0x6073;
            put(data,p,word(data,p)^(x>>>16));
        }
    }
    private static void block(byte[] a,int p,int len,int n){
        int c=crc(a,p,len);
        check(c==word(a,p+len+2)&&c==word(a,TABLE+n*2),"Bloco inválido. Salve no jogo e saia.");
    }
    public WfcVisit(byte[] a){
        check(a.length==524288 && (a[0x1941f]==22||a[0x1941f]==23),"Use White 2 ou Black 2 com progresso salvo.");
        check(crc(a,TABLE,148)==word(a,0x25fa2),"Índice do save inválido.");
        block(a,0x18e00,0x534,26);
        block(a,0x19400,0xb0,27);
        block(a,FOREST,0x850,60);
        snapshot=a.clone();
        int count=a[0x18e04]&255;
        check(count>=1&&count<=6,"Equipe indisponível.");
        for(int i=0;i<count;i++){
            int pos=0x18e08+i*220;
            byte[] p=Arrays.copyOfRange(a,pos,pos+220);
            int pid=word(p,0)|(word(p,2)<<16);
            stream(p,8,136,word(p,6));stream(p,136,220,pid);
            int sum=0;
            for(int j=8;j<136;j+=2)sum+=word(p,j);
            check((sum&65535)==word(p,6)&&word(p,4)==0,"Equipe inválida.");
            int permutation=((pid>>>13)&31)%24;
            ArrayList<Integer> parts=new ArrayList<>(Arrays.asList(0,1,2,3));
            int[] offset=new int[4];int k=8;
            for(int divisor:new int[]{6,2,1,1}){
                offset[parts.remove(permutation/divisor)]=k;k+=32;permutation%=divisor;
            }
            if((p[offset[1]+19]&64)!=0)continue;
            int dex=word(p,offset[0]),level=p[140]&255;
            check(dex>=1&&dex<=649&&level>=1&&level<=100,"Membro inválido.");
            StringBuilder nickname=new StringBuilder();
            for(int j=0;j<20;j+=2){
                char ch=(char)word(p,offset[2]+j);
                if(ch==65535||ch==0)break;
                if(Character.isLetterOrDigit(ch)||" -.'♀♂".indexOf(ch)>=0)nickname.append(ch);
            }
            team.add((i+1)+" • "+nickname+" • Nº "+dex+" • Nv. "+level);
        }
        check(!team.isEmpty(),"Equipe sem companheiros disponíveis.");
    }
    public String[] choices(){return team.toArray(new String[0]);}
    public byte[] deliver(byte[] latest,int index){
        check(index>=0&&index<species.length,"Encontro inválido.");
        check(MessageDigest.isEqual(snapshot,latest),"Progresso mudou. Inicie outra visita.");
        byte[] output=latest.clone();
        int seed=word(output,FOREST+2124)|(word(output,FOREST+2126)<<16);
        stream(output,FOREST,FOREST+2120,seed);
        int slot=-1;
        for(int i=0;i<530;i++){
            int pos=FOREST+4*i,id=word(output,pos)&1023;
            check(id<=649,"Floresta inválida.");
            check(id!=species[index],"Espécie já presente na floresta.");
            if(i>=50&&i<70&&slot<0&&word(output,pos)==0&&word(output,pos+2)==0)slot=pos;
        }
        check(slot>=0,"Primeira área cheia.");
        int entry=species[index]+2048*moves[index]+(1<<21);
        put(output,slot,entry);put(output,slot+2,entry>>>16);
        stream(output,FOREST,FOREST+2120,seed);
        int c=crc(output,FOREST,2128);
        put(output,0x23252,c);put(output,TABLE+120,c);put(output,0x25fa2,crc(output,TABLE,148));
        new WfcVisit(output);
        return output;
    }
}
