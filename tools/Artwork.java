import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.Random;
import javax.imageio.ImageIO;

// Original procedural overhead artwork. One longitudinal metre is 96 pixels.
class Artwork {
    static final int[] team={0,1,0,2,2,3,4,5,4,6,6,5,3,7,8,7,9,9,8,10,1,10};
    static final int[] numbers={12,3,63,16,44,81,41,5,30,10,43,27,1,87,23,31,77,11,55,18,6,14};
    static final int[] paint={0xbfcbd0,0x202c55,0xe81527,0xff7900,0xf1f5ff,0xaab4c4,
        0x1571df,0xe7ebed,0x1742bc,0xdedbd6,0x006d5c};
    static final int[] trim={0x06e4c2,0xffc526,0xffffff,0x191b21,0x203df0,0xf31c22,
        0xfe8bcc,0xc8112a,0x2de4fa,0x242531,0xc4f62f};
    static Graphics2D g;
    static final Color black=new Color(12,15,20), edge=new Color(59,63,70);
    static void rect(Color c,int x,int y,int w,int h,int r) {
        g.setColor(c); g.fillRoundRect(x,y,w,h,r,r);
    }
    static void panel(Paint c,int... pairs) {
        Path2D.Float p=new Path2D.Float();
        p.moveTo(pairs[0],pairs[1]);
        for(int i=2;i<pairs.length;i+=2)p.lineTo(pairs[i],pairs[i+1]);
        p.closePath(); g.setPaint(c); g.fill(p);
    }
    static void car(int id) {
        int t=team[id]; Color base=new Color(paint[t]), stripe=new Color(trim[t]);
        for(int mirror: new int[]{1,-1}) {
            AffineTransform save=g.getTransform();
            g.scale(1,mirror);
            panel(black,45,0,61,31,106,38,116,76,290,76,320,49,332,20,440,9,482,0);
            panel(edge,102,58,139,68,295,68,300,72,109,72);
            for(int x:new int[]{82,398}) {
                panel(edge,x-42,9,x,82,x+44,10,x+39,10,x,64,x-36,9);
                rect(black,x-6,13,12,70,3);
                rect(edge,x-4,10,2,64,1);
            }
            panel(new GradientPaint(0,0,base,0,67,base.darker().darker()),
                58,0,85,11,158,29,235,60,296,62,317,44,305,15,333,0);
            panel(stripe,100,14,181,31,248,53,284,54,277,59,238,58,153,25);
            panel(black,258,41,305,51,317,42,313,33,276,36);
            for(int j=0;j<5;j++) panel(black,166+j*9,13+j*2,171+j*9,14+j*2,180+j*9,28+j*2,177+j*9,27+j*2);
            rect(base,299,58,16,9,4);
            panel(black,441,0,444,84,493,91,511,36,510,0);
            for(int j=0;j<4;j++) {
                int x=447+j*13;
                panel(j==0?stripe:base,x,13,x,80,x+6,86,x+9,27);
                panel(edge,x,34,x,82,x+2,83,x+2,34);
            }
            rect(base,444,84,52,5,3);
            rect(black,1,0,53,61,3);
            rect(stripe,3,57,51,5,3);
            rect(base,6,0,16,53,1);rect(edge,28,0,3,54,1);
            rect(base,35,0,11,52,1);
            g.setTransform(save);
        }
        panel(new GradientPaint(0,-24,base.brighter(),0,24,base.darker()),
            56,0,129,-18,210,-28,288,-28,344,-17,478,-9,506,-4,
            506,4,478,9,344,17,288,28,210,28,129,18);
        panel(stripe,84,0,206,-6,221,0,206,6);
        rect(black,209,-21,81,42,36);
        rect(edge,212,-17,11,34,10);
        Color helmet=Color.getHSBColor((id*0.271f)%1,0.84f,1);
        rect(helmet,233,-15,32,30,30);
        rect(new Color(255,255,255,185),238,-11,15,7,8);
        rect(black,255,-12,6,24,7);
        g.setColor(edge);g.setStroke(new BasicStroke(5));g.drawRoundRect(227,-19,58,38,36,36);
        rect(black,278,-3,21,6,2);
        rect(stripe,392,-3,109,6,4);
        g.setFont(new Font("SansSerif",Font.BOLD|Font.ITALIC,27));
        g.setColor(base.getRed()+base.getGreen()+base.getBlue()>510?black:Color.WHITE);
        g.drawString(""+numbers[id],317,10);
        rect(new Color(255,59,27),0,-7,4,14,2);
    }
    static void region(StringBuilder file,String name,int x,int y,int w,int h){
        file.append(name+"\n  rotate: false\n  xy: "+x+", "+y+"\n  size: "+w+", "+h+
            "\n  orig: "+w+", "+h+"\n  offset: 0, 0\n  index: -1\n");
    }
    public static void main(String[] args) throws Exception {
        BufferedImage atlas=new BufferedImage(2048,2048,BufferedImage.TYPE_INT_ARGB);
        g=atlas.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        StringBuilder f=new StringBuilder("cars.png\nsize: 2048, 2048\nformat: RGBA8888\nfilter: MipMapLinearLinear, Linear\nrepeat: none\n");
        for(int id=0;id<22;id++) {
            int x=8+(id%3)*528, y=8+(id/3)*208;
            g.setTransform(AffineTransform.getTranslateInstance(x,y+96));
            car(id); region(f,"body"+id,x,y,512,192);
        }
        g.setTransform(AffineTransform.getTranslateInstance(1620,8));
        rect(black,0,0,70,32,8);
        for(int j=1;j<69;j++) {
            int b=(int)(14+30*Math.sin(j/70.0*Math.PI));
            rect(new Color(b,b+2,b+6),j,3,1,26,0);
        }
        rect(edge,3,4,64,1,1); rect(edge,3,27,64,1,1);
        region(f,"tire",1620,8,70,32);
        g.dispose();
        Files.writeString(Path.of("assets/cars.atlas"),f);
        ImageIO.write(atlas,"png",new File("assets/cars.png"));
        BufferedImage tile=new BufferedImage(256,256,BufferedImage.TYPE_INT_RGB);
        Random rng=new Random(2610);
        for(int i=0;i<256;i++)for(int j=0;j<256;j++) {
            int light=53+rng.nextInt(20)+(int)(3*Math.cos(i*0.14726));
            tile.setRGB(i,j,new Color(light,light+3,light+9).getRGB());
        }
        ImageIO.write(tile,"png",new File("assets/asphalt.png"));
    }
}
