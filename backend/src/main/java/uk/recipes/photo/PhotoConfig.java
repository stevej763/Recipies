package uk.recipes.photo;

import java.net.URI;
import java.nio.file.Path;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.http.apache5.Apache5HttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

/**
 * S3-compatible storage when S3_ENDPOINT is set, otherwise a local folder (PHOTO_FOLDER).
 */
@Configuration(proxyBeanMethods = false)
class PhotoConfig {

	@Bean(destroyMethod = "close")
	@ConditionalOnExpression("!'${recipes.photos.s3.endpoint:}'.isBlank()")
	S3Client photoS3Client(@Value("${recipes.photos.s3.endpoint}") String endpoint,
			@Value("${recipes.photos.s3.region:garage}") String region,
			@Value("${recipes.photos.s3.access-key}") String accessKey,
			@Value("${recipes.photos.s3.secret-key}") String secretKey) {
		return S3Client.builder()
			.endpointOverride(URI.create(endpoint))
			.region(Region.of(region))
			.credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKey, secretKey)))
			// Garage and most other S3-compatible stores want bucket names in the path.
			.forcePathStyle(true)
			// Only send and check checksums the API requires; not every S3-compatible store supports the newer ones.
			.requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
			.responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
			.httpClientBuilder(Apache5HttpClient.builder())
			.build();
	}

	@Bean
	@ConditionalOnExpression("!'${recipes.photos.s3.endpoint:}'.isBlank()")
	PhotoStore s3PhotoStore(S3Client photoS3Client, @Value("${recipes.photos.s3.bucket}") String bucket) {
		return new S3PhotoStore(photoS3Client, bucket);
	}

	@Bean
	@ConditionalOnExpression("'${recipes.photos.s3.endpoint:}'.isBlank()")
	PhotoStore folderPhotoStore(@Value("${recipes.photos.folder}") String folder) {
		return new FolderPhotoStore(Path.of(folder));
	}
}
