/*
 * H.264 encoder element that hands raw frames to the Android MediaCodec service of the Winlator app.
 *
 * This library is free software; you can redistribute it and/or modify it under the terms of the GNU Lesser
 * General Public License as published by the Free Software Foundation; either version 2.1 of the License, or
 * (at your option) any later version.
 */

#include <errno.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include <sys/mman.h>
#include <sys/socket.h>
#include <sys/un.h>

#include <gst/gst.h>
#include <gst/video/video.h>
#include <gst/video/gstvideoencoder.h>

#define SERVER_ENV "ANDROID_MEDIACODEC_SERVER"

enum
{
    REQUEST_CONFIGURE = 1,
    REQUEST_ENCODE = 2,
    REQUEST_SET_BITRATE = 3,
};

#define ENCODE_FLAG_KEYFRAME 1

#define DEFAULT_BITRATE 10000000

typedef struct
{
    GstVideoEncoder parent;
    int socket;
    guint8 *frame_data;
    gsize frame_size;
    guint bitrate;
    GstVideoCodecState *input_state;
} GstMediaCodecH264Enc;

typedef struct
{
    GstVideoEncoderClass parent_class;
} GstMediaCodecH264EncClass;

enum
{
    PROP_0,
    PROP_BITRATE,
};

GType gst_media_codec_h264_enc_get_type(void);
G_DEFINE_TYPE(GstMediaCodecH264Enc, gst_media_codec_h264_enc, GST_TYPE_VIDEO_ENCODER)

#define GST_MEDIA_CODEC_H264_ENC(obj) ((GstMediaCodecH264Enc *)(obj))

GST_DEBUG_CATEGORY_STATIC(media_codec_debug);
#define GST_CAT_DEFAULT media_codec_debug

static GstStaticPadTemplate sink_template = GST_STATIC_PAD_TEMPLATE("sink", GST_PAD_SINK, GST_PAD_ALWAYS,
        GST_STATIC_CAPS("video/x-raw, format = (string) NV12, width = (int) [ 16, 4096 ], height = (int) [ 16, 4096 ], "
                        "framerate = (fraction) [ 0/1, MAX ]"));

static GstStaticPadTemplate src_template = GST_STATIC_PAD_TEMPLATE("src", GST_PAD_SRC, GST_PAD_ALWAYS,
        GST_STATIC_CAPS("video/x-h264, stream-format = (string) byte-stream, alignment = (string) au"));

static gboolean send_all(int fd, const void *data, gsize size)
{
    const guint8 *ptr = data;

    while (size)
    {
        ssize_t n = send(fd, ptr, size, MSG_NOSIGNAL);
        if (n < 0 && errno == EINTR) continue;
        if (n <= 0) return FALSE;
        ptr += n;
        size -= n;
    }
    return TRUE;
}

static gboolean recv_all(int fd, void *data, gsize size)
{
    guint8 *ptr = data;

    while (size)
    {
        ssize_t n = recv(fd, ptr, size, 0);
        if (n < 0 && errno == EINTR) continue;
        if (n <= 0) return FALSE;
        ptr += n;
        size -= n;
    }
    return TRUE;
}

static gboolean send_request(int fd, guint8 code, const void *data, gint32 length)
{
    guint8 header[5];

    header[0] = code;
    memcpy(header + 1, &length, sizeof(length));
    return send_all(fd, header, sizeof(header)) && send_all(fd, data, length);
}

static int recv_fd(int fd, guint8 *status)
{
    char control[CMSG_SPACE(sizeof(int))];
    struct iovec iov = {status, 1};
    struct msghdr msg = {0};
    struct cmsghdr *cmsg;
    int received = -1;

    msg.msg_iov = &iov;
    msg.msg_iovlen = 1;
    msg.msg_control = control;
    msg.msg_controllen = sizeof(control);

    if (recvmsg(fd, &msg, MSG_CMSG_CLOEXEC) != 1) return -1;

    for (cmsg = CMSG_FIRSTHDR(&msg); cmsg; cmsg = CMSG_NXTHDR(&msg, cmsg))
    {
        if (cmsg->cmsg_level == SOL_SOCKET && cmsg->cmsg_type == SCM_RIGHTS)
            memcpy(&received, CMSG_DATA(cmsg), sizeof(int));
    }
    return received;
}

static void close_session(GstMediaCodecH264Enc *self)
{
    if (self->frame_data)
    {
        munmap(self->frame_data, self->frame_size);
        self->frame_data = NULL;
    }
    if (self->socket >= 0)
    {
        close(self->socket);
        self->socket = -1;
    }
}

static gboolean open_session(GstMediaCodecH264Enc *self, const GstVideoInfo *info)
{
    struct sockaddr_un addr = {.sun_family = AF_UNIX};
    const char *path = getenv(SERVER_ENV);
    gint32 config[6];
    guint8 status = 1;
    int shm_fd;

    if (!path || strlen(path) >= sizeof(addr.sun_path))
    {
        GST_ERROR_OBJECT(self, "%s is not set", SERVER_ENV);
        return FALSE;
    }
    strcpy(addr.sun_path, path);

    if ((self->socket = socket(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC, 0)) < 0
            || connect(self->socket, (struct sockaddr *)&addr, sizeof(addr)) < 0)
    {
        GST_ERROR_OBJECT(self, "Failed to connect to %s: %s", path, strerror(errno));
        close_session(self);
        return FALSE;
    }

    config[0] = GST_VIDEO_INFO_WIDTH(info);
    config[1] = GST_VIDEO_INFO_HEIGHT(info);
    config[2] = GST_VIDEO_INFO_FPS_N(info) > 0 ? GST_VIDEO_INFO_FPS_N(info) : 60;
    config[3] = GST_VIDEO_INFO_FPS_N(info) > 0 ? GST_VIDEO_INFO_FPS_D(info) : 1;
    config[4] = self->bitrate;
    config[5] = 0;

    self->frame_size = config[0] * config[1] * 3 / 2;
    if (!send_request(self->socket, REQUEST_CONFIGURE, config, sizeof(config))
            || (shm_fd = recv_fd(self->socket, &status)) < 0 || status != 0)
    {
        GST_ERROR_OBJECT(self, "The MediaCodec service could not create a %dx%d encoder", config[0], config[1]);
        close_session(self);
        return FALSE;
    }

    self->frame_data = mmap(NULL, self->frame_size, PROT_READ | PROT_WRITE, MAP_SHARED, shm_fd, 0);
    close(shm_fd);
    if (self->frame_data == MAP_FAILED)
    {
        self->frame_data = NULL;
        close_session(self);
        return FALSE;
    }
    return TRUE;
}

static gboolean gst_media_codec_h264_enc_stop(GstVideoEncoder *encoder)
{
    GstMediaCodecH264Enc *self = GST_MEDIA_CODEC_H264_ENC(encoder);

    close_session(self);
    if (self->input_state)
    {
        gst_video_codec_state_unref(self->input_state);
        self->input_state = NULL;
    }
    return TRUE;
}

static gboolean gst_media_codec_h264_enc_set_format(GstVideoEncoder *encoder, GstVideoCodecState *state)
{
    GstMediaCodecH264Enc *self = GST_MEDIA_CODEC_H264_ENC(encoder);
    GstVideoCodecState *output_state;
    GstCaps *caps;

    close_session(self);
    if (!open_session(self, &state->info))
        return FALSE;

    if (self->input_state)
        gst_video_codec_state_unref(self->input_state);
    self->input_state = gst_video_codec_state_ref(state);

    caps = gst_caps_new_simple("video/x-h264", "stream-format", G_TYPE_STRING, "byte-stream",
            "alignment", G_TYPE_STRING, "au", NULL);
    output_state = gst_video_encoder_set_output_state(encoder, caps, state);
    gst_video_codec_state_unref(output_state);
    return gst_video_encoder_negotiate(encoder);
}

static GstFlowReturn finish_packets(GstMediaCodecH264Enc *self)
{
    GstVideoEncoder *encoder = GST_VIDEO_ENCODER(self);
    GstFlowReturn ret = GST_FLOW_OK;
    gint32 count;

    if (!recv_all(self->socket, &count, sizeof(count)))
        return GST_FLOW_ERROR;

    while (count-- > 0)
    {
        GstVideoCodecFrame *frame;
        GstBuffer *buffer;
        GstMapInfo map;
        gint64 frame_number;
        gint32 flags, size;

        if (!recv_all(self->socket, &frame_number, sizeof(frame_number))
                || !recv_all(self->socket, &flags, sizeof(flags))
                || !recv_all(self->socket, &size, sizeof(size))
                || size < 0
                || !(buffer = gst_buffer_new_allocate(NULL, size, NULL)))
            return GST_FLOW_ERROR;

        gst_buffer_map(buffer, &map, GST_MAP_WRITE);
        if (!recv_all(self->socket, map.data, size))
        {
            gst_buffer_unmap(buffer, &map);
            gst_buffer_unref(buffer);
            return GST_FLOW_ERROR;
        }
        gst_buffer_unmap(buffer, &map);

        if (!(frame = gst_video_encoder_get_frame(encoder, frame_number)))
        {
            gst_buffer_unref(buffer);
            continue;
        }

        if (flags & ENCODE_FLAG_KEYFRAME)
            GST_VIDEO_CODEC_FRAME_SET_SYNC_POINT(frame);
        else
            GST_VIDEO_CODEC_FRAME_UNSET_SYNC_POINT(frame);
        frame->output_buffer = buffer;

        if ((ret = gst_video_encoder_finish_frame(encoder, frame)) != GST_FLOW_OK)
            break;
    }
    return ret;
}

static GstFlowReturn gst_media_codec_h264_enc_handle_frame(GstVideoEncoder *encoder, GstVideoCodecFrame *frame)
{
    GstMediaCodecH264Enc *self = GST_MEDIA_CODEC_H264_ENC(encoder);
    GstVideoFrame video_frame;
    struct
    {
        gint64 frame_number;
        gint32 flags;
    } __attribute__((packed)) request;
    guint plane, row;

    if (!self->frame_data || !self->input_state)
    {
        gst_video_codec_frame_unref(frame);
        return GST_FLOW_NOT_NEGOTIATED;
    }

    if (!gst_video_frame_map(&video_frame, &self->input_state->info, frame->input_buffer, GST_MAP_READ))
    {
        gst_video_codec_frame_unref(frame);
        return GST_FLOW_ERROR;
    }

    for (plane = 0; plane < 2; plane++)
    {
        guint width = GST_VIDEO_FRAME_WIDTH(&video_frame);
        guint height = plane ? (GST_VIDEO_FRAME_HEIGHT(&video_frame) + 1) / 2 : GST_VIDEO_FRAME_HEIGHT(&video_frame);
        guint8 *dst = self->frame_data + (plane ? GST_VIDEO_FRAME_WIDTH(&video_frame) * GST_VIDEO_FRAME_HEIGHT(&video_frame) : 0);
        const guint8 *src = GST_VIDEO_FRAME_PLANE_DATA(&video_frame, plane);
        gint stride = GST_VIDEO_FRAME_PLANE_STRIDE(&video_frame, plane);

        for (row = 0; row < height; row++)
            memcpy(dst + row * width, src + row * stride, width);
    }
    gst_video_frame_unmap(&video_frame);

    request.frame_number = frame->system_frame_number;
    request.flags = GST_VIDEO_CODEC_FRAME_IS_FORCE_KEYFRAME(frame) ? ENCODE_FLAG_KEYFRAME : 0;
    gst_video_codec_frame_unref(frame);

    if (!send_request(self->socket, REQUEST_ENCODE, &request, sizeof(request)))
        return GST_FLOW_ERROR;
    return finish_packets(self);
}

static void gst_media_codec_h264_enc_set_property(GObject *object, guint id, const GValue *value, GParamSpec *pspec)
{
    GstMediaCodecH264Enc *self = GST_MEDIA_CODEC_H264_ENC(object);

    switch (id)
    {
    case PROP_BITRATE:
        self->bitrate = g_value_get_uint(value);
        if (self->socket >= 0)
        {
            gint32 bitrate = self->bitrate;
            send_request(self->socket, REQUEST_SET_BITRATE, &bitrate, sizeof(bitrate));
        }
        break;
    default:
        G_OBJECT_WARN_INVALID_PROPERTY_ID(object, id, pspec);
        break;
    }
}

static void gst_media_codec_h264_enc_get_property(GObject *object, guint id, GValue *value, GParamSpec *pspec)
{
    GstMediaCodecH264Enc *self = GST_MEDIA_CODEC_H264_ENC(object);

    switch (id)
    {
    case PROP_BITRATE:
        g_value_set_uint(value, self->bitrate);
        break;
    default:
        G_OBJECT_WARN_INVALID_PROPERTY_ID(object, id, pspec);
        break;
    }
}

static void gst_media_codec_h264_enc_init(GstMediaCodecH264Enc *self)
{
    self->socket = -1;
    self->bitrate = DEFAULT_BITRATE;
}

static void gst_media_codec_h264_enc_class_init(GstMediaCodecH264EncClass *klass)
{
    GObjectClass *object_class = G_OBJECT_CLASS(klass);
    GstElementClass *element_class = GST_ELEMENT_CLASS(klass);
    GstVideoEncoderClass *encoder_class = GST_VIDEO_ENCODER_CLASS(klass);

    object_class->set_property = gst_media_codec_h264_enc_set_property;
    object_class->get_property = gst_media_codec_h264_enc_get_property;
    g_object_class_install_property(object_class, PROP_BITRATE,
            g_param_spec_uint("bitrate", "Bitrate", "Bitrate in bit/s", 100000, 200000000, DEFAULT_BITRATE,
                    G_PARAM_READWRITE | G_PARAM_STATIC_STRINGS));

    gst_element_class_add_static_pad_template(element_class, &sink_template);
    gst_element_class_add_static_pad_template(element_class, &src_template);
    gst_element_class_set_static_metadata(element_class, "Android MediaCodec H.264 encoder",
            "Codec/Encoder/Video/Hardware", "Encodes H.264 video with Android MediaCodec through the Winlator app",
            "Winlator");

    encoder_class->stop = gst_media_codec_h264_enc_stop;
    encoder_class->set_format = gst_media_codec_h264_enc_set_format;
    encoder_class->handle_frame = gst_media_codec_h264_enc_handle_frame;
}

static gboolean plugin_init(GstPlugin *plugin)
{
    GST_DEBUG_CATEGORY_INIT(media_codec_debug, "mediacodec", 0, "Android MediaCodec");
    return gst_element_register(plugin, "mediacodech264enc", GST_RANK_PRIMARY, gst_media_codec_h264_enc_get_type());
}

#define PACKAGE "winlator"
#define VERSION "1.0"

GST_PLUGIN_DEFINE(GST_VERSION_MAJOR, GST_VERSION_MINOR, mediacodec, "Android MediaCodec through the Winlator app",
        plugin_init, VERSION, "LGPL", PACKAGE, "https://github.com/cliff101/winlator-evo")
