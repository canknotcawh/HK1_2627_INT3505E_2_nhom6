package com.soa.gr6.lms.service.imple;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import javax.imageio.ImageIO;

/** QR adapter for the standalone V6 test preview tool. */
public final class V6PreviewQr {
    private V6PreviewQr() {}

    public static void main(String[] args) throws Exception {
        if ("mark".equals(args[0])) {
            var source = ImageIO.read(Path.of(args[1]).toFile());
            var image = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
            image.setRGB(0, 0, source.getWidth(), source.getHeight(),
                    source.getRGB(0, 0, source.getWidth(), source.getHeight(), null, 0, source.getWidth()),
                    0, source.getWidth());
            BookPreviewQrMarks.draw(image, args[3], Integer.parseInt(args[4]));
            if (!ImageIO.write(image, "png", Path.of(args[2]).toFile())) {
                throw new IllegalStateException("PNG writer unavailable");
            }
        } else if ("inspect".equals(args[0])) {
            var image = BookPreviewImages.readImage(Files.readAllBytes(Path.of(args[1])), true);
            var regions = new ArrayList<>(BookPreviewQrMarks.scan(image, null, 0, 0, () -> {}).regions());
            var evidence = PreviewQrDecoder.qrEvidence(regions);
            if (evidence == null) {
                regions.addAll(BookPreviewQrMarks.scanWithChromaCompensation(image, () -> {}));
                evidence = PreviewQrDecoder.qrEvidence(regions);
            }
            if (evidence != null && Arrays.asList(args).subList(5, args.length).contains(evidence.fingerprint())) {
                int page = Integer.parseInt(args[2]);
                int width = Integer.parseInt(args[3]);
                int height = Integer.parseInt(args[4]);
                if (evidence.regions().stream().allMatch(region -> region.pageNumber() == page
                        && BookPreviewQrMarks.originalBox(width, height, region.cell()) != null)) {
                    System.out.println(evidence.fingerprint());
                }
            }
        } else {
            throw new IllegalArgumentException("Expected mark or inspect");
        }
    }
}
