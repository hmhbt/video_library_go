package main

import (
	"log"
	"os"
	"strings"
)

type LogLevel int

const (
	LevelDebug LogLevel = iota
	LevelInfo
	LevelWarn
	LevelError
)

var currentLogLevel = LevelInfo

func init() {
	lvl := strings.ToLower(os.Getenv("LOG_LEVEL"))
	switch lvl {
	case "debug":
		currentLogLevel = LevelDebug
	case "info":
		currentLogLevel = LevelInfo
	case "warn", "warning":
		currentLogLevel = LevelWarn
	case "error":
		currentLogLevel = LevelError
	}
}

func debugf(format string, v ...interface{}) {
	if currentLogLevel <= LevelDebug {
		log.Printf("[DEBUG] "+format, v...)
	}
}

func infof(format string, v ...interface{}) {
	if currentLogLevel <= LevelInfo {
		log.Printf("[INFO] "+format, v...)
	}
}

func warnf(format string, v ...interface{}) {
	if currentLogLevel <= LevelWarn {
		log.Printf("[WARN] "+format, v...)
	}
}

func errorf(format string, v ...interface{}) {
	if currentLogLevel <= LevelError {
		log.Printf("[ERROR] "+format, v...)
	}
}

// SetLogLevel 运行时动态设置日志级别
func SetLogLevel(level string) {
	switch strings.ToLower(level) {
	case "debug":
		currentLogLevel = LevelDebug
	case "info":
		currentLogLevel = LevelInfo
	case "warn", "warning":
		currentLogLevel = LevelWarn
	case "error":
		currentLogLevel = LevelError
	default:
		currentLogLevel = LevelInfo
	}
}
