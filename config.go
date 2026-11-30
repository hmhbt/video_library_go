package main

import (
	"fmt"
	"os"

	"gopkg.in/yaml.v3"
)

// Config 根配置结构
type Config struct {
	Server      ServerConfig   `yaml:"server"`
	Directories []string       `yaml:"directories"`
	Database    DatabaseConfig `yaml:"database"`
	Paths       PathsConfig    `yaml:"paths"`
	Log         LogConfig      `yaml:"log"`
	API         APIConfig      `yaml:"api"`
}

type ServerConfig struct {
	Host           string   `yaml:"host"`
	Port           int      `yaml:"port"`
	TrustedProxies []string `yaml:"trusted_proxies"` // ★ 可信反代的「直连来源 IP」；留空 = 不采信客户端 IP 头
}

type DatabaseConfig struct {
	Path string `yaml:"path"`
}

type PathsConfig struct {
	Static    string `yaml:"static"`
	ActorRoot string `yaml:"actor_root"` // ★ 新增：空 = 未配置，跳过绝对/统一演员目录分支
}

type LogConfig struct {
	Level string `yaml:"level"`
}

type APIConfig struct {
	DefaultPerPage int `yaml:"default_per_page"`
	MaxPerPage     int `yaml:"max_per_page"`
}

// 全局配置实例
var appConfig *Config

// LoadConfig 从 YAML 文件加载配置
func LoadConfig(path string) (*Config, error) {
	data, err := os.ReadFile(path)
	if err != nil {
		return nil, fmt.Errorf("读取配置文件失败 %s: %w", path, err)
	}

	cfg := &Config{
		// 默认值
		Server: ServerConfig{
			Host: "0.0.0.0",
			Port: 5000,
		},
		Database: DatabaseConfig{
			Path: "library.db",
		},
		Paths: PathsConfig{
			Static:    "static",
			ActorRoot: "", // ★ 新增
		},
		Log: LogConfig{
			Level: "info",
		},
		API: APIConfig{
			DefaultPerPage: 100,
			MaxPerPage:     500,
		},
	}

	if err := yaml.Unmarshal(data, cfg); err != nil {
		return nil, fmt.Errorf("解析配置文件失败: %w", err)
	}

	// 校验
	if len(cfg.Directories) == 0 {
		return nil, fmt.Errorf("配置文件中未指定任何扫描目录 (directories)")
	}
	// ★ 新增：目录存在性校验，避免配错根时静默扫到 0 部视频
	for _, d := range cfg.Directories {
		if st, err := os.Stat(d); err != nil || !st.IsDir() {
			return nil, fmt.Errorf("扫描目录不存在或不是目录: %q", d)
		}
	}
	if cfg.Server.Port <= 0 || cfg.Server.Port > 65535 {
		// ★ 新增：不再静默回退
		warnf("server.port=%d 非法，回退到 5000", cfg.Server.Port)
		cfg.Server.Port = 5000
	}
	if cfg.Log.Level == "" {
		cfg.Log.Level = "info"
	}
	if cfg.Paths.Static == "" {
		cfg.Paths.Static = "static"
	}

	return cfg, nil
}

// Addr 返回 "host:port" 格式
func (c *Config) Addr() string {
	return fmt.Sprintf("%s:%d", c.Server.Host, c.Server.Port)
}
