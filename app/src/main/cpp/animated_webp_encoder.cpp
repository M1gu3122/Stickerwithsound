#include <jni.h>

#include <algorithm>
#include <cstdint>
#include <cstring>
#include <limits>
#include <memory>
#include <new>
#include <stdexcept>
#include <string>
#include <vector>

#include <webp/decode.h>
#include <webp/demux.h>
#include <webp/encode.h>
#include <webp/mux.h>

namespace {
constexpr int kWidth = 512;
constexpr int kHeight = 512;
constexpr int kRgbaBytes = kWidth * kHeight * 4;
constexpr int kMinDurationMs = 8;
constexpr int kMinClipDurationMs = kMinDurationMs * 2;
constexpr int kMaxDurationMs = 10'000;
constexpr int kMaxFrames = 300;
constexpr size_t kMaxNativeReturnBytes = 4u * 1024u * 1024u;

struct EncoderSession {
  WebPAnimEncoder* encoder = nullptr;
  float quality = 85.0f;
  int frame_count = 0;
  int last_timestamp_ms = -1;
  bool has_transparency = false;

  ~EncoderSession() {
    if (encoder != nullptr) WebPAnimEncoderDelete(encoder);
  }
};

void Throw(JNIEnv* env, const char* class_name, const std::string& message) {
  if (env->ExceptionCheck()) return;
  jclass exception_class = env->FindClass(class_name);
  if (exception_class == nullptr) return;
  env->ThrowNew(exception_class, message.c_str());
  env->DeleteLocalRef(exception_class);
}

void ThrowIllegalArgument(JNIEnv* env, const std::string& message) {
  Throw(env, "java/lang/IllegalArgumentException", message);
}

void ThrowIllegalState(JNIEnv* env, const std::string& message) {
  Throw(env, "java/lang/IllegalStateException", message);
}

void ThrowSizeLimit(JNIEnv* env, const char* message) {
  if (env->ExceptionCheck()) return;
  jclass exception_class = env->FindClass(
      "com/stickersonoro/editor/media/AnimatedWebpEncoder$SizeLimitException");
  if (exception_class == nullptr) return;
  jmethodID constructor = env->GetMethodID(exception_class, "<init>", "(Ljava/lang/String;)V");
  if (constructor == nullptr) {
    env->DeleteLocalRef(exception_class);
    return;
  }
  jstring detail = env->NewStringUTF(message);
  if (detail != nullptr) {
    jobject exception = env->NewObject(exception_class, constructor, detail);
    if (exception != nullptr) env->Throw(static_cast<jthrowable>(exception));
    env->DeleteLocalRef(detail);
  }
  env->DeleteLocalRef(exception_class);
}

void WrapStillImageAsAnimation(WebPData* data, int duration_ms) {
  WebPMux* mux = WebPMuxNew();
  if (mux == nullptr) throw std::runtime_error("libwebp could not create animation mux");
  WebPMuxAnimParams params{};
  params.bgcolor = 0;
  params.loop_count = 0;
  WebPMuxError status = WebPMuxSetAnimationParams(mux, &params);
  WebPMuxFrameInfo frame{};
  frame.bitstream = *data;
  frame.x_offset = 0;
  frame.y_offset = 0;
  frame.id = WEBP_CHUNK_ANMF;
  frame.dispose_method = WEBP_MUX_DISPOSE_NONE;
  frame.blend_method = WEBP_MUX_NO_BLEND;
  // libwebp collapses fully static input to a still image. Keep its pixels
  // exact while representing the selected clip as two timed animation frames.
  frame.duration = duration_ms / 2;
  if (status == WEBP_MUX_OK) status = WebPMuxPushFrame(mux, &frame, 1);
  frame.duration = duration_ms - frame.duration;
  if (status == WEBP_MUX_OK) status = WebPMuxPushFrame(mux, &frame, 1);
  WebPData animated;
  WebPDataInit(&animated);
  if (status == WEBP_MUX_OK) status = WebPMuxAssemble(mux, &animated);
  WebPMuxDelete(mux);
  if (status != WEBP_MUX_OK) {
    WebPDataClear(&animated);
    throw std::runtime_error("libwebp could not wrap a static clip as timed animation");
  }
  WebPDataClear(data);
  *data = animated;
}

void ValidateWebp(const uint8_t* bytes, size_t size, int duration_ms, int frame_count,
                  bool contains_transparency) {
  if (bytes == nullptr || size == 0) {
    throw std::runtime_error("Encoded WebP is empty");
  }
  WebPData data;
  WebPDataInit(&data);
  data.bytes = bytes;
  data.size = size;
  WebPDemuxer* demux = WebPDemux(&data);
  if (demux == nullptr) throw std::runtime_error("libwebp rejected the output container");

  const uint32_t flags = WebPDemuxGetI(demux, WEBP_FF_FORMAT_FLAGS);
  const uint32_t width = WebPDemuxGetI(demux, WEBP_FF_CANVAS_WIDTH);
  const uint32_t height = WebPDemuxGetI(demux, WEBP_FF_CANVAS_HEIGHT);
  const uint32_t actual_frames = WebPDemuxGetI(demux, WEBP_FF_FRAME_COUNT);
  if ((flags & ANIMATION_FLAG) == 0 || width != kWidth || height != kHeight ||
      actual_frames == 0 || actual_frames > static_cast<uint32_t>(frame_count)) {
    const std::string detail = "Output dimensions/animation/frame count mismatch (flags=" +
                               std::to_string(flags) + ", width=" + std::to_string(width) +
                               ", height=" + std::to_string(height) + ", frames=" +
                               std::to_string(actual_frames) + ", expected=" +
                               std::to_string(frame_count) + ")";
    WebPDemuxDelete(demux);
    throw std::runtime_error(detail);
  }

  uint32_t total_duration_ms = 0;
  bool frame_alpha = false;
  WebPIterator iterator;
  std::memset(&iterator, 0, sizeof(iterator));
  if (!WebPDemuxGetFrame(demux, 1, &iterator)) {
    WebPDemuxDelete(demux);
    throw std::runtime_error("Animated WebP contains no decodable frames");
  }
  do {
    if (iterator.duration < kMinDurationMs || iterator.duration > duration_ms ||
        total_duration_ms > static_cast<uint32_t>(duration_ms - iterator.duration)) {
      WebPDemuxReleaseIterator(&iterator);
      WebPDemuxDelete(demux);
      throw std::runtime_error("Output frame timing is outside supported limits");
    }
    total_duration_ms += static_cast<uint32_t>(iterator.duration);
    frame_alpha = frame_alpha || iterator.has_alpha != 0;
  } while (WebPDemuxNextFrame(&iterator));
  WebPDemuxReleaseIterator(&iterator);
  WebPDemuxDelete(demux);

  if (total_duration_ms != static_cast<uint32_t>(duration_ms)) {
    throw std::runtime_error("Output animation duration does not match the selected clip");
  }
  if (contains_transparency && ((flags & ALPHA_FLAG) == 0 || !frame_alpha)) {
    throw std::runtime_error("Output did not preserve source transparency");
  }

  // Decode the complete animation to catch damaged frame payloads and check the actual alpha
  // channel, rather than trusting container flags alone.
  WebPAnimDecoderOptions options;
  if (!WebPAnimDecoderOptionsInit(&options)) {
    throw std::runtime_error("libwebp animation decoder ABI is unavailable");
  }
  options.color_mode = MODE_RGBA;
  options.use_threads = 0;
  WebPAnimDecoder* decoder = WebPAnimDecoderNew(&data, &options);
  if (decoder == nullptr) throw std::runtime_error("libwebp could not decode the output animation");
  WebPAnimInfo info;
  bool valid = WebPAnimDecoderGetInfo(decoder, &info) != 0 &&
               info.canvas_width == kWidth && info.canvas_height == kHeight &&
               info.frame_count == actual_frames;
  bool decoded_transparency = false;
  int decoded_frames = 0;
  while (valid && WebPAnimDecoderHasMoreFrames(decoder)) {
    uint8_t* rgba = nullptr;
    int timestamp_ms = 0;
    if (!WebPAnimDecoderGetNext(decoder, &rgba, &timestamp_ms) || rgba == nullptr) {
      valid = false;
      break;
    }
    ++decoded_frames;
    if (contains_transparency && !decoded_transparency) {
      for (size_t i = 3; i < static_cast<size_t>(kRgbaBytes); i += 4) {
        if (rgba[i] != 0xff) {
          decoded_transparency = true;
          break;
        }
      }
    }
  }
  WebPAnimDecoderDelete(decoder);
  if (!valid || decoded_frames != static_cast<int>(actual_frames) ||
      (contains_transparency && !decoded_transparency)) {
    throw std::runtime_error("Output animation or alpha channel failed decode validation");
  }
}

EncoderSession* Session(jlong value) {
  if (value == 0) throw std::invalid_argument("Encoder session is not initialized");
  return reinterpret_cast<EncoderSession*>(static_cast<intptr_t>(value));
}
}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_stickersonoro_editor_media_AnimatedWebpEncoder_nativeCreate(JNIEnv* env, jclass,
                                                                    jint quality) {
  try {
    if (quality < 1 || quality > 100) throw std::invalid_argument("Quality must be 1-100");
    WebPAnimEncoderOptions options;
    if (!WebPAnimEncoderOptionsInit(&options)) {
      throw std::runtime_error("libwebp animation encoder ABI is unavailable");
    }
    options.anim_params.loop_count = 0;
    options.anim_params.bgcolor = 0;
    options.allow_mixed = 0;
    options.minimize_size = 0;
    options.kmin = 0;
    options.kmax = 0;
    std::unique_ptr<EncoderSession> session(new EncoderSession());
    session->quality = static_cast<float>(quality);
    session->encoder = WebPAnimEncoderNew(kWidth, kHeight, &options);
    if (session->encoder == nullptr) throw std::runtime_error("libwebp could not create encoder");
    return static_cast<jlong>(reinterpret_cast<intptr_t>(session.release()));
  } catch (const std::exception& error) {
    ThrowIllegalState(env, error.what());
  } catch (...) {
    ThrowIllegalState(env, "Unknown native encoder initialization error");
  }
  return 0;
}

extern "C" JNIEXPORT void JNICALL
Java_com_stickersonoro_editor_media_AnimatedWebpEncoder_nativeAddFrame(
    JNIEnv* env, jclass, jlong handle, jbyteArray rgba, jint timestamp_ms) {
  try {
    EncoderSession* session = Session(handle);
    if (rgba == nullptr || env->GetArrayLength(rgba) != kRgbaBytes) {
      throw std::invalid_argument("Frame must be exactly 512x512 RGBA");
    }
    if (session->frame_count >= kMaxFrames) {
      throw std::invalid_argument("Clip exceeds the 300 frame limit");
    }
    if ((session->frame_count == 0 && timestamp_ms != 0) || timestamp_ms < 0 ||
        timestamp_ms >= kMaxDurationMs ||
        (session->frame_count > 0 && timestamp_ms - session->last_timestamp_ms < kMinDurationMs)) {
      throw std::invalid_argument("Frame timestamps must be ordered with at least 8 ms spacing");
    }

    std::vector<uint8_t> pixels(kRgbaBytes);
    env->GetByteArrayRegion(rgba, 0, kRgbaBytes, reinterpret_cast<jbyte*>(pixels.data()));
    if (env->ExceptionCheck()) return;
    for (size_t i = 3; i < pixels.size(); i += 4) {
      if (pixels[i] != 0xff) {
        session->has_transparency = true;
        break;
      }
    }

    WebPPicture picture;
    if (!WebPPictureInit(&picture)) throw std::runtime_error("libwebp picture ABI is unavailable");
    picture.width = kWidth;
    picture.height = kHeight;
    picture.use_argb = 1;
    if (!WebPPictureImportRGBA(&picture, pixels.data(), kWidth * 4)) {
      const std::string error = picture.error_code == VP8_ENC_ERROR_OUT_OF_MEMORY
                                    ? "libwebp ran out of memory importing a frame"
                                    : "libwebp rejected an RGBA frame";
      WebPPictureFree(&picture);
      throw std::runtime_error(error);
    }
    WebPConfig config;
    if (!WebPConfigInit(&config)) {
      WebPPictureFree(&picture);
      throw std::runtime_error("libwebp encoder ABI is unavailable");
    }
    config.quality = session->quality;
    config.method = 4;
    config.alpha_quality = 100;
    config.exact = 1;
    const int added = WebPAnimEncoderAdd(session->encoder, &picture, timestamp_ms, &config);
    WebPPictureFree(&picture);
    if (!added) {
      const char* error = WebPAnimEncoderGetError(session->encoder);
      throw std::runtime_error(error == nullptr || error[0] == '\0'
                                   ? "libwebp failed to encode a frame"
                                   : error);
    }
    session->last_timestamp_ms = timestamp_ms;
    ++session->frame_count;
  } catch (const std::invalid_argument& error) {
    ThrowIllegalArgument(env, error.what());
  } catch (const std::exception& error) {
    ThrowIllegalState(env, error.what());
  } catch (...) {
    ThrowIllegalState(env, "Unknown native frame encoding error");
  }
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_stickersonoro_editor_media_AnimatedWebpEncoder_nativeFinish(
    JNIEnv* env, jclass, jlong handle, jint clip_duration_ms) {
  try {
    EncoderSession* session = Session(handle);
    if (session->frame_count < 2 || session->frame_count > kMaxFrames ||
        clip_duration_ms < kMinClipDurationMs || clip_duration_ms > kMaxDurationMs ||
        clip_duration_ms - session->last_timestamp_ms < kMinDurationMs) {
      throw std::invalid_argument("Frame count or final frame duration is outside supported limits");
    }
    if (!WebPAnimEncoderAdd(session->encoder, nullptr, clip_duration_ms, nullptr)) {
      const char* error = WebPAnimEncoderGetError(session->encoder);
      throw std::runtime_error(error == nullptr || error[0] == '\0'
                                   ? "libwebp could not finalize the last frame"
                                   : error);
    }
    WebPData data;
    WebPDataInit(&data);
    if (!WebPAnimEncoderAssemble(session->encoder, &data)) {
      const char* error = WebPAnimEncoderGetError(session->encoder);
      const std::string message = error == nullptr || error[0] == '\0'
                                      ? "libwebp could not assemble the animation"
                                      : error;
      WebPDataClear(&data);
      throw std::runtime_error(message);
    }
    if (data.size > kMaxNativeReturnBytes) {
      WebPDataClear(&data);
      ThrowSizeLimit(env, "Animated WebP attempt exceeds the 4 MiB native return ceiling");
      return nullptr;
    }
    WebPDemuxer* demux = WebPDemux(&data);
    if (demux == nullptr) {
      WebPDataClear(&data);
      throw std::runtime_error("libwebp rejected the assembled output container");
    }
    const uint32_t flags = WebPDemuxGetI(demux, WEBP_FF_FORMAT_FLAGS);
    WebPDemuxDelete(demux);
    if ((flags & ANIMATION_FLAG) == 0) {
      WrapStillImageAsAnimation(&data, clip_duration_ms);
    }
    if (data.size > kMaxNativeReturnBytes) {
      WebPDataClear(&data);
      ThrowSizeLimit(env, "Animated WebP remux exceeds the 4 MiB native return ceiling");
      return nullptr;
    }
    ValidateWebp(data.bytes, data.size, clip_duration_ms, session->frame_count,
                 session->has_transparency);
    if (data.size > static_cast<size_t>(std::numeric_limits<jsize>::max())) {
      WebPDataClear(&data);
      throw std::runtime_error("Encoded output is too large for Android");
    }
    jbyteArray result = env->NewByteArray(static_cast<jsize>(data.size));
    if (result != nullptr) {
      env->SetByteArrayRegion(result, 0, static_cast<jsize>(data.size),
                              reinterpret_cast<const jbyte*>(data.bytes));
    }
    WebPDataClear(&data);
    return result;
  } catch (const std::invalid_argument& error) {
    ThrowIllegalArgument(env, error.what());
  } catch (const std::exception& error) {
    ThrowIllegalState(env, error.what());
  } catch (...) {
    ThrowIllegalState(env, "Unknown native animation finalization error");
  }
  return nullptr;
}

extern "C" JNIEXPORT void JNICALL
Java_com_stickersonoro_editor_media_AnimatedWebpEncoder_nativeDestroy(
    JNIEnv*, jclass, jlong handle) {
  delete reinterpret_cast<EncoderSession*>(static_cast<intptr_t>(handle));
}
