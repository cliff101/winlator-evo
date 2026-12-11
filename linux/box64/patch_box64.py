#!/usr/bin/env python3
# Wraps the library functions Ubuntu 26.04's x86_64 libraries use that box64 v0.4.5-2 lacks. Usage: patch_box64.py <box64 source>
import re
import sys

WRAPPED = sys.argv[1] + "/src/wrapped/"


def patch(name, changes):
    path = WRAPPED + name
    source = open(path).read()
    for anchor, replacement in changes:
        assert anchor in source, name + " changed upstream: " + anchor.strip()
        source = source.replace(anchor, replacement, 1)
    open(path, "w").write(source)


def enable(name, signatures):
    patch(name, [("//GO(%s, \n" % symbol, "GO(%s, %s)\n" % (symbol, signature)) for symbol, signature in signatures])


# what libxcb allocates for replies, events and errors is freed by the program: with its own allocator when it has one
XCB_TO_GUEST = [
    ("xcb_parse_display", "iFpppp", "iFEpppp"), ("xcb_poll_for_event", "pFb", "pFEp"),
    ("xcb_poll_for_queued_event", "pFb", "pFEp"), ("xcb_poll_for_reply", "iFbupp", "iFEpupp"),
    ("xcb_poll_for_reply64", "iFbUpp", "iFEpUpp"), ("xcb_poll_for_special_event", "pFbp", "pFEpp"),
    ("xcb_request_check", "pFbu", "pFEpu"), ("xcb_wait_for_event", "pFb", "pFEp"),
    ("xcb_wait_for_reply", "pFbup", "pFEpup"), ("xcb_wait_for_reply64", "pFbUp", "pFEpUp"),
    ("xcb_wait_for_special_event", "pFbp", "pFEpp"),
]
patch("wrappedlibxcb_private.h", [("GO(%s, %s)\n" % (f, old), "GOM(%s, %s)\n" % (f, new)) for f, old, new in XCB_TO_GUEST])
patch("wrappedlibxcb.c", [
    ('#include "myalign.h"\n', '''#include "myalign.h"
#include "guestalloc.h"
#include <malloc.h>
'''),
    ("EXPORT void* my_xcb_connect(x64emu_t* emu, void* dispname, void* screen)\n", '''static void* to_guest_heap(void* p)
{
    if(!p || !guest_alloc_is_active())
        return p;
    size_t n = malloc_usable_size(p);
    void* g = guest_malloc(n);
    if(!g)
        return p;
    memcpy(g, p, n);
    free(p);
    return g;
}

EXPORT int my_xcb_parse_display(x64emu_t* emu, void* name, char** host, int* display, int* screen)
{
    int ret = my->xcb_parse_display(name, host, display, screen);
    if(ret && host)
        *host = to_guest_heap(*host);
    return ret;
}

EXPORT void* my_xcb_poll_for_event(x64emu_t* emu, void* c)
{
    return to_guest_heap(my->xcb_poll_for_event(align_xcb_connection(c)));
}

EXPORT void* my_xcb_poll_for_queued_event(x64emu_t* emu, void* c)
{
    return to_guest_heap(my->xcb_poll_for_queued_event(align_xcb_connection(c)));
}

EXPORT int my_xcb_poll_for_reply(x64emu_t* emu, void* c, uint32_t request, void** reply, void** error)
{
    int ret = my->xcb_poll_for_reply(align_xcb_connection(c), request, reply, error);
    if(reply)
        *reply = to_guest_heap(*reply);
    if(error)
        *error = to_guest_heap(*error);
    return ret;
}

EXPORT int my_xcb_poll_for_reply64(x64emu_t* emu, void* c, uint64_t request, void** reply, void** error)
{
    int ret = my->xcb_poll_for_reply64(align_xcb_connection(c), request, reply, error);
    if(reply)
        *reply = to_guest_heap(*reply);
    if(error)
        *error = to_guest_heap(*error);
    return ret;
}

EXPORT void* my_xcb_poll_for_special_event(x64emu_t* emu, void* c, void* se)
{
    return to_guest_heap(my->xcb_poll_for_special_event(align_xcb_connection(c), se));
}

EXPORT void* my_xcb_request_check(x64emu_t* emu, void* c, uint32_t cookie)
{
    return to_guest_heap(my->xcb_request_check(align_xcb_connection(c), cookie));
}

EXPORT void* my_xcb_wait_for_event(x64emu_t* emu, void* c)
{
    return to_guest_heap(my->xcb_wait_for_event(align_xcb_connection(c)));
}

EXPORT void* my_xcb_wait_for_reply(x64emu_t* emu, void* c, uint32_t request, void** error)
{
    void* ret = my->xcb_wait_for_reply(align_xcb_connection(c), request, error);
    if(error)
        *error = to_guest_heap(*error);
    return to_guest_heap(ret);
}

EXPORT void* my_xcb_wait_for_reply64(x64emu_t* emu, void* c, uint64_t request, void** error)
{
    void* ret = my->xcb_wait_for_reply64(align_xcb_connection(c), request, error);
    if(error)
        *error = to_guest_heap(*error);
    return to_guest_heap(ret);
}

EXPORT void* my_xcb_wait_for_special_event(x64emu_t* emu, void* c, void* se)
{
    return to_guest_heap(my->xcb_wait_for_special_event(align_xcb_connection(c), se));
}

EXPORT void* my_xcb_connect(x64emu_t* emu, void* dispname, void* screen)
'''),
])
# programs built against mpg123 1.32+ call the *2 names
patch("wrappedmpg123_private.h", [
    ("GO(mpg123_enc_from_id3, iFC)\n", "GO(mpg123_enc_from_id3, iFC)\nGO(mpg123_enc_from_id3_2, iFC)\n"),
    ("GO(mpg123_eq, iFpiid)\n", "GO(mpg123_eq, iFpiid)\nGO(mpg123_eq2, iFpiid)\n"),
    ("GO(mpg123_geteq, dFpii)\n", "GO(mpg123_geteq, dFpii)\nGO(mpg123_geteq2, dFpii)\n"),
    ("GO(mpg123_getpar, iFpipp)\n", "GO(mpg123_getpar, iFpipp)\nGO(mpg123_getpar2, iFpipp)\n"),
    ("GO(mpg123_getstate, iFpipp)\n", "GO(mpg123_getstate, iFpipp)\nGO(mpg123_getstate2, iFpipp)\n"),
    ("GO(mpg123_par, iFpild)\n", "GO(mpg123_par, iFpild)\nGO(mpg123_par2, iFpild)\n"),
    ("GO(mpg123_store_utf8, iFpipL)\n", "GO(mpg123_store_utf8, iFpipL)\nGO(mpg123_store_utf8_2, iFpipL)\n"),
])
enable("wrappedgomp_private.h", [
    ("omp_init_lock", "vFp"), ("omp_destroy_lock", "vFp"), ("omp_set_lock", "vFp"), ("omp_unset_lock", "vFp"),
    ("omp_test_lock", "iFp"), ("omp_init_nest_lock", "vFp"), ("omp_destroy_nest_lock", "vFp"),
    ("omp_set_nest_lock", "vFp"), ("omp_unset_nest_lock", "vFp"), ("omp_test_nest_lock", "iFp"),
])
enable("wrappedlibbsd_private.h", [("strunvis", "iFpp"), ("strvis", "iFppi"), ("vis", "pFpiii")])
patch("wrappedopencl_private.h", [
    ("//GO(clGetExtensionFunctionAddress, \n", "GOM(clGetExtensionFunctionAddress, pFEp)\n"),
    ("//GO(clGetExtensionFunctionAddressForPlatform, \n", "GOM(clGetExtensionFunctionAddressForPlatform, pFEpp)\n"),
])
patch("wrappedopencl.c", [
    ('#include "wrappedlib_init.h"', '''// extensions are reported as missing
EXPORT void* my_clGetExtensionFunctionAddress(x64emu_t* emu, void* name)
{
    return NULL;
}

EXPORT void* my_clGetExtensionFunctionAddressForPlatform(x64emu_t* emu, void* platform, void* name)
{
    return NULL;
}

#include "wrappedlib_init.h"'''),
])
# GMarkupParser holds callbacks (glib-compile-schemas, GtkBuilder files)
patch("wrappedglib2_private.h", [("GO(g_markup_parse_context_push, vFppp)\n", "GOM(g_markup_parse_context_push, vFEppp)\n")])
patch("wrappedglib2.c", [
    ('''EXPORT void* my_g_markup_parse_context_new(x64emu_t* emu, void* parser, uint32_t flags, void* data, void* destroy)
{
    return my->g_markup_parse_context_new(parser, flags, data, findDestroyFct(destroy));
}
''', '''typedef struct my_GMarkupParser_s {
    void (*start_element)(void* context, void* name, void* attribute_names, void* attribute_values, void* data, void* error);
    void (*end_element)(void* context, void* name, void* data, void* error);
    void (*text)(void* context, void* text, size_t length, void* data, void* error);
    void (*passthrough)(void* context, void* text, size_t length, void* data, void* error);
    void (*error)(void* context, void* error, void* data);
} my_GMarkupParser_t;

#define SUPER() GO(0) GO(1) GO(2) GO(3) GO(4) GO(5) GO(6) GO(7)
#define GO(A)   \\
static my_GMarkupParser_t my_markupparser_##A = {0};                                                                        \\
static my_GMarkupParser_t* ref_markupparser_##A = NULL;                                                                     \\
static void my_markup_start_element_##A(void* context, void* name, void* names, void* values, void* data, void* error) {    \\
    RunFunctionFmt((uintptr_t)ref_markupparser_##A->start_element, "pppppp", context, name, names, values, data, error);    \\
}                                                                                                                           \\
static void my_markup_end_element_##A(void* context, void* name, void* data, void* error) {                                 \\
    RunFunctionFmt((uintptr_t)ref_markupparser_##A->end_element, "pppp", context, name, data, error);                       \\
}                                                                                                                           \\
static void my_markup_text_##A(void* context, void* text, size_t length, void* data, void* error) {                         \\
    RunFunctionFmt((uintptr_t)ref_markupparser_##A->text, "ppLpp", context, text, length, data, error);                     \\
}                                                                                                                           \\
static void my_markup_passthrough_##A(void* context, void* text, size_t length, void* data, void* error) {                  \\
    RunFunctionFmt((uintptr_t)ref_markupparser_##A->passthrough, "ppLpp", context, text, length, data, error);              \\
}                                                                                                                           \\
static void my_markup_error_##A(void* context, void* error, void* data) {                                                   \\
    RunFunctionFmt((uintptr_t)ref_markupparser_##A->error, "ppp", context, error, data);                                    \\
}                                                                                                                           \\
static my_GMarkupParser_t* fill_markupparser_##A(my_GMarkupParser_t* parser) {                                              \\
    ref_markupparser_##A = parser;                                                                                          \\
    my_markupparser_##A.start_element = parser->start_element?GetNativeOrAlt(parser->start_element, my_markup_start_element_##A):NULL; \\
    my_markupparser_##A.end_element = parser->end_element?GetNativeOrAlt(parser->end_element, my_markup_end_element_##A):NULL;         \\
    my_markupparser_##A.text = parser->text?GetNativeOrAlt(parser->text, my_markup_text_##A):NULL;                                     \\
    my_markupparser_##A.passthrough = parser->passthrough?GetNativeOrAlt(parser->passthrough, my_markup_passthrough_##A):NULL;         \\
    my_markupparser_##A.error = parser->error?GetNativeOrAlt(parser->error, my_markup_error_##A):NULL;                                 \\
    return &my_markupparser_##A;                                                                                            \\
}
SUPER()
#undef GO
static my_GMarkupParser_t* findMarkupParser(my_GMarkupParser_t* parser)
{
    if(!parser) return parser;
    // the same address may hold another parser by now
    #define GO(A) if(ref_markupparser_##A == parser) return fill_markupparser_##A(parser);
    SUPER()
    #undef GO
    #define GO(A) if(!ref_markupparser_##A) return fill_markupparser_##A(parser);
    SUPER()
    #undef GO
    printf_log(LOG_NONE, "Warning, no more slot for glib2 GMarkupParser\\n");
    return NULL;
}
#undef SUPER

EXPORT void* my_g_markup_parse_context_new(x64emu_t* emu, void* parser, uint32_t flags, void* data, void* destroy)
{
    return my->g_markup_parse_context_new(findMarkupParser(parser), flags, data, findDestroyFct(destroy));
}

EXPORT void my_g_markup_parse_context_push(x64emu_t* emu, void* context, void* parser, void* data)
{
    my->g_markup_parse_context_push(context, findMarkupParser(parser), data);
}
'''),
])
# g_markup_collect_attributes has no va_list variant: its arguments are passed on one by one
patch("wrappedglib2.c", [
    ('''    CREATE_VALIST_FROM_VAARG(b, emu->scratch, 6);
    return my->g_markup_collect_attributes(element_name, attribute_names, attribute_values, error, first_type, first_attr, VARARGS);
''', '''    // the destination of first_attr, then type, name and destination of each other attribute, up to G_MARKUP_COLLECT_INVALID
    uintptr_t a[%d] = {0};
    int n = 0;
    if(first_type) {
        a[n++] = b[0];
        while(n < %d && (uint32_t)b[n]) {
            a[n] = b[n]; a[n+1] = b[n+1]; a[n+2] = b[n+2];
            n += 3;
        }
        if(n >= %d && (uint32_t)b[n]) printf_log(LOG_NONE, "Warning, too many attributes for g_markup_collect_attributes\\n");
    }
    return my->g_markup_collect_attributes(element_name, attribute_names, attribute_values, error, first_type, first_attr, %s);
''' % (3 * 16 + 1, 3 * 15 + 1, 3 * 15 + 1, ", ".join("a[%d]" % i for i in range(3 * 16 + 1)))),
])
patch("wrappedlibdl.c", [
    ("static void* my_dlsym_internal_unlocked(x64emu_t* emu, void *handle, void *symbol, int version, const char* vername)\n", '''// FFmpeg 8 removed avcodec_close: avcodec_free_context, which programs call after it, now frees what it did
static int compat_avcodec_close(void* context)
{
    return 0;
}

static uintptr_t compat_symbol(library_t* lib, const char* name)
{
    if(!strcmp(name, "avcodec_close") && strstr(GetNameLib(lib), "libavcodec.so."))
        return AddCheckBridge(my_context->system, iFp, compat_avcodec_close, 0, "avcodec_close");
    return 0;
}

static void* my_dlsym_internal_unlocked(x64emu_t* emu, void *handle, void *symbol, int version, const char* vername)
'''),
    ("        if(my_dlsym_lib(dl->dllibs[nlib].lib, rsymbol, &start, &end, version, vername)==0) {\n",
     '''        if(my_dlsym_lib(dl->dllibs[nlib].lib, rsymbol, &start, &end, version, vername)==0) {
            if((start = compat_symbol(dl->dllibs[nlib].lib, rsymbol))) {
                pthread_mutex_unlock(&mutex);
                return (void*)start;
            }
'''),
])

# the SSE and AVX vector math functions box64 leaves out, computed per element with libm
path = WRAPPED + "wrappedlibmvec_private.h"
header = open(path).read()
implemented = open(WRAPPED + "wrappedlibmvec.c").read()
functions = []


def vector_function(match):
    symbol, isa, lanes, args, base = match.groups()
    double = lanes == ("2" if isa == "b" else "4")
    shape = ("v2d" if double else "v4f") if isa == "b" else ("v4d" if double else "v8f")
    if "my_%s(" % symbol not in implemented:
        functions.append("EXPORT void my_%s(x64emu_t* emu)\n{\n    apply_%s_%s(emu, %s);\n}\n" %
                         (symbol, shape, "unary" if args == "v" else "binary", base))
    return "GOM(%s, vFEv)" % symbol


header = re.sub(r"^//GO\((_ZGV([bcd])N(\d+)(vv?)_(\w+)), vFv\)$", vector_function, header, flags=re.M)
assert functions, "wrappedlibmvec_private.h changed upstream"
open(path, "w").write(header)
patch("wrappedlibmvec.c", [("// Try to load the native libmvec.so.1", "\n".join(functions) + "\n// Try to load the native libmvec.so.1")])

# a library loaded again after dlclose gets the addresses it had, so the dynarec jump tables (never freed) are reused
patch("../custommem.c", [
    ("void* find47bitBlockElf(size_t size, int mainbin, uintptr_t mask)\n{\n    static void* startingpoint = NULL;\n",
     "static void* startingpoint = NULL;\n\nvoid* find47bitBlockElf(size_t size, int mainbin, uintptr_t mask)\n{\n"),
    ("void* find31bitBlockElf(size_t size, int mainbin, uintptr_t mask)\n",
     '''void releaseElfBlock(void* addr)
{
    if(addr>=(void*)(have48bits?0x7fff00000000LL:0x3f00000000LL) && addr<startingpoint)
        startingpoint = addr;
}

void* find31bitBlockElf(size_t size, int mainbin, uintptr_t mask)
'''),
])
patch("../include/custommem.h", [
    ("void* find47bitBlockElf(size_t size, int mainbin, uintptr_t mask);\n",
     "void* find47bitBlockElf(size_t size, int mainbin, uintptr_t mask);\nvoid releaseElfBlock(void* addr);\n"),
])
patch("../elfs/elfloader.c", [
    ("        InternalMunmap(head->raw, head->raw_size);\n",
     "        InternalMunmap(head->raw, head->raw_size);\n        if(!head->vaddr)\n            releaseElfBlock(head->raw);\n"),
])
