#include "shader_program.h"

#include <android/log.h>
#include <vector>

#define LOG_TAG "HeavenShader"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace heaven {

ShaderProgram::~ShaderProgram() {
    destroy();
}

GLuint ShaderProgram::compileStage(GLenum type, const char* src, const char* debugName) {
    GLuint shader = glCreateShader(type);
    if (!shader) return 0;

    glShaderSource(shader, 1, &src, nullptr);
    glCompileShader(shader);

    GLint compiled = 0;
    glGetShaderiv(shader, GL_COMPILE_STATUS, &compiled);
    if (!compiled) {
        GLint logLen = 0;
        glGetShaderiv(shader, GL_INFO_LOG_LENGTH, &logLen);
        std::vector<char> log(static_cast<size_t>(logLen > 1 ? logLen : 1));
        glGetShaderInfoLog(shader, logLen, nullptr, log.data());
        LOGE("[%s] Shader compile error (%s): %s",
             debugName,
             type == GL_VERTEX_SHADER ? "VERT" : "FRAG",
             log.data());
        glDeleteShader(shader);
        return 0;
    }
    return shader;
}

bool ShaderProgram::compileAndLink(const char* vertexSrc, const char* fragmentSrc, const char* debugName) {
    destroy();

    GLuint vs = compileStage(GL_VERTEX_SHADER, vertexSrc, debugName);
    if (!vs) return false;

    GLuint fs = compileStage(GL_FRAGMENT_SHADER, fragmentSrc, debugName);
    if (!fs) {
        glDeleteShader(vs);
        return false;
    }

    GLuint prog = glCreateProgram();
    if (!prog) {
        glDeleteShader(vs);
        glDeleteShader(fs);
        return false;
    }

    glAttachShader(prog, vs);
    glAttachShader(prog, fs);
    glLinkProgram(prog);

    glDeleteShader(vs);
    glDeleteShader(fs);

    GLint linked = 0;
    glGetProgramiv(prog, GL_LINK_STATUS, &linked);
    if (!linked) {
        GLint logLen = 0;
        glGetProgramiv(prog, GL_INFO_LOG_LENGTH, &logLen);
        std::vector<char> log(static_cast<size_t>(logLen > 1 ? logLen : 1));
        glGetProgramInfoLog(prog, logLen, nullptr, log.data());
        LOGE("[%s] Program link error: %s", debugName, log.data());
        glDeleteProgram(prog);
        return false;
    }

    program_ = prog;
    return true;
}

void ShaderProgram::destroy() {
    if (program_ != 0) {
        glDeleteProgram(program_);
        program_ = 0;
    }
}

GLint ShaderProgram::uniformLocation(const char* name) const {
    return program_ ? glGetUniformLocation(program_, name) : -1;
}

} // namespace heaven
