import {
  BadRequestException,
  INestApplication,
  ValidationPipe,
} from '@nestjs/common';

export function configureApp(app: INestApplication) {
  app.setGlobalPrefix('api/v1');

  app.useGlobalPipes(
    new ValidationPipe({
      whitelist: true,
      forbidNonWhitelisted: true,
      transform: true,
      exceptionFactory: (errors) =>
        new BadRequestException({
          code: 'INVALID_PAYLOAD',
          message: 'Dữ liệu gửi lên không hợp lệ.',
          fields: [...new Set(errors.map((error) => error.property))],
        }),
    }),
  );
}
