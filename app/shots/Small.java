import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.*;
import javax.imageio.*;
import javax.imageio.stream.FileImageOutputStream;

/** java Small.java FROM TO: every PNG smaller, as a JPEG, so that the branch with the pictures stays light. */
public class Small {
    public static void main(String[] a) throws Exception {
        Path from = Path.of(a[0]), to = Path.of(a[1]);
        for (Path f : Files.walk(from).filter(Files::isRegularFile).toList()) {
            Path o = to.resolve(from.relativize(f));
            Files.createDirectories(o.getParent());
            if (!f.toString().endsWith(".png")) { Files.copy(f, o, StandardCopyOption.REPLACE_EXISTING); continue; }
            BufferedImage p = null;
            try { p = ImageIO.read(f.toFile()); } catch (Exception e) { System.err.println(f + ": " + e); }
            if (p == null) { if (Files.size(f) > 0) Files.copy(f, o, StandardCopyOption.REPLACE_EXISTING); continue; }      // better a large picture than none
            int w = p.getWidth() * 3 / 5, h = p.getHeight() * 3 / 5;
            BufferedImage s = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            var g = s.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(p, 0, 0, w, h, null);
            g.dispose();
            ImageWriter iw = ImageIO.getImageWritersByFormatName("jpg").next();
            ImageWriteParam q = iw.getDefaultWriteParam();
            q.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            q.setCompressionQuality(0.82f);
            File j = new File(o.toString().replaceAll("png$", "jpg"));
            j.delete();
            try (var out = new FileImageOutputStream(j)) { iw.setOutput(out); iw.write(null, new IIOImage(s, null, null), q); }
            iw.dispose();
        }
    }
}
