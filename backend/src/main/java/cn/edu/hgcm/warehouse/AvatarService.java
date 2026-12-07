package cn.edu.hgcm.warehouse;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
class AvatarService {
    private final CoreService core;
    private final Path directory;
    AvatarService(CoreService core, @Value("${app.upload-dir}") String directory) {
        this.core = core; this.directory = Path.of(directory).toAbsolutePath().normalize();
    }

    @Transactional
    public Dto.EmployeeView upload(MultipartFile file) throws IOException {
        Employee employee = core.current(true);
        if (file.isEmpty() || file.getSize() > 2 * 1024 * 1024) throw Rules.bad("头像需小于 2 MB");
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(file.getBytes()))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw Rules.bad("请上传 PNG 或 JPEG 图片");
            ImageReader reader = readers.next();
            try {
                reader.setInput(input);
                if (reader.getWidth(0) != reader.getHeight(0) || reader.getWidth(0) > 2048) throw Rules.bad("头像必须为正方形，边长不超过 2048 像素");
                BufferedImage image = reader.read(0);
                Files.createDirectories(directory);
                String name = UUID.randomUUID() + ".png";
                ImageIO.write(image, "png", directory.resolve(name).toFile());
                employee.avatar = "/api/avatars/" + name;
                return core.employeeView(employee);
            } finally { reader.dispose(); }
        }
    }

    @Transactional(readOnly = true)
    public byte[] read(String name) throws IOException {
        core.current(false);
        if (!name.matches("[a-f0-9-]{36}\\.png")) throw Rules.missing();
        Path path = directory.resolve(name).normalize();
        if (!path.startsWith(directory) || !Files.isRegularFile(path)) throw Rules.missing();
        return Files.readAllBytes(path);
    }
}
